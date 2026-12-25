//! Terracotta: a room over the relay, for a LAN world.
//!
//! The pages are the launcher's own (a card in its settings) and the in-game hub's own (a tab
//! beside the controls'): cards, buttons and type as every other page has them. The relay itself is
//! reached through the app's `TerracottaManager` (packaging/android/java), on a thread of its own —
//! starting a room asks Android to allow the VPN and can take a while.

use std::sync::{Mutex, OnceLock};

/// The shape of a room code, as the relay writes it.
pub const CODE_HINT: &str = "U/XXXX-XXXX-XXXX-XXXX";

/// The relay, as the activity lends it: `TerracottaManager` reached over JNI by the app's own
/// crate (the library builds and runs without Android). Installed once at startup, before a page
/// is drawn; absent, the pages still draw and the buttons refuse with nothing to say.
pub struct Api {
    pub state: fn() -> Option<String>,
    pub host: fn() -> Option<String>,
    pub join: fn(&str, &str) -> Option<String>,
    pub stop: fn(),
    pub clipboard: fn(&str),
}

static API: OnceLock<Api> = OnceLock::new();

/// Hands the pages the activity's relay. The first install wins; a later one is ignored.
pub fn install(api: Api) {
    let _ = API.set(api);
}

fn api() -> Option<&'static Api> {
    API.get()
}

/// The last state the relay reported, as the JSON `TerracottaManager.state()` returns. Polled off
/// the UI thread: the first fetch can block for a second while EasyTier starts.
static LATEST: Mutex<String> = Mutex::new(String::new());
/// What the last host or join refused with, for the page to show once.
static NOTICE: Mutex<Option<String>> = Mutex::new(None);
static WORKER: OnceLock<()> = OnceLock::new();

fn start_worker() {
    WORKER.get_or_init(|| {
        #[cfg(target_os = "android")]
        std::thread::spawn(|| {
            loop {
                if let Some(json) = api().and_then(|relay| (relay.state)()) {
                    *LATEST
                        .lock()
                        .unwrap_or_else(std::sync::PoisonError::into_inner) = json;
                }
                std::thread::sleep(std::time::Duration::from_millis(1200));
            }
        });
    });
}

/// What the relay last said: its state id, the room code and the forwarded port.
#[derive(Default)]
pub struct Relay {
    pub state: String,
    pub room: Option<String>,
    pub port: Option<u16>,
}

/// The relay's state as the worker last fetched it; the pages read it each frame without a lock of
/// their own, so a page drawn behind `&self` still follows the room.
pub fn relay() -> Relay {
    start_worker();
    let json = LATEST
        .lock()
        .unwrap_or_else(std::sync::PoisonError::into_inner)
        .clone();
    Relay {
        state: field(&json, "state").unwrap_or_default().to_owned(),
        room: find_room(&json),
        port: field(&json, "server_port")
            .or_else(|| field(&json, "port"))
            .and_then(|port| port.parse().ok()),
    }
}

/// Terracotta's page: the code being typed, what the relay says, and the last refusal.
#[derive(Default)]
pub struct Terracotta {
    /// The characters the player typed, without the `U/` the relay prefixes every room with.
    pub code: String,
    /// A refusal or confirmation to show under the buttons.
    pub notice: Option<String>,
    /// The in-game page's keypad is up: the room code is being typed.
    pub keypad: bool,
}

impl Terracotta {
    /// Takes the last refusal from the worker; both pages call this once a frame.
    pub fn tick(&mut self) {
        start_worker();
        if let Some(note) = NOTICE
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner)
            .take()
        {
            self.notice = Some(note);
        }
    }

    /// Where the relay stands, in the page's words.
    pub fn status(&self) -> String {
        let relay = relay();
        match relay.state.as_str() {
            "host-scanning" => "正在创建房间…".to_owned(),
            "host-starting" => "正在准备房间…".to_owned(),
            "host-ok" => match &relay.room {
                Some(room) => format!("作为房主等待 · {room}"),
                None => "作为房主等待".to_owned(),
            },
            "guest-connecting" => "正在加入房间…".to_owned(),
            "guest-starting" => "正在连接…".to_owned(),
            "guest-ok" => match relay.port {
                Some(port) => format!("已连接 · 127.0.0.1:{port}"),
                None => "已连接".to_owned(),
            },
            "exception" => "联机出错".to_owned(),
            _ => "等待中".to_owned(),
        }
    }

    /// The settings card's badge: one word for where the relay stands.
    pub fn badge(&self) -> &'static str {
        match relay().state.as_str() {
            "host-ok" => "作为房主等待",
            "guest-ok" => "已连接",
            "exception" => "联机出错",
            _ => "等待中",
        }
    }

    /// What the room field shows: the code with the relay's `U/`, or nothing to type over.
    pub fn field_text(&self) -> String {
        if self.code.is_empty() {
            String::new()
        } else {
            format!("U/{}", self.code)
        }
    }

    /// Types into the room field: a character appended, or the last one deleted.
    pub fn type_char(&mut self, ch: char) {
        if self.code.len() >= 20 {
            return;
        }
        let upper = ch.to_ascii_uppercase();
        if upper.is_ascii_alphanumeric() || upper == '-' {
            self.code.push(upper);
        }
    }

    pub fn backspace(&mut self) {
        self.code.pop();
    }

    /// Starts waiting as host: the relay opens a room, the player's world must be open to LAN.
    pub fn host(&mut self) {
        self.notice = None;
        #[cfg(target_os = "android")]
        std::thread::spawn(|| {
            if let Some(error) = api().and_then(|relay| (relay.host)()) {
                *NOTICE
                    .lock()
                    .unwrap_or_else(std::sync::PoisonError::into_inner) = Some(error);
            }
        });
    }

    /// Joins a friend's room by its code; `player` is the name the relay shows the host.
    pub fn join(&mut self, player: &str) {
        self.notice = None;
        let room = self.field_text();
        if room.trim_start_matches("U/").len() < 8 {
            self.notice = Some(format!("房间号形如 {CODE_HINT}，填好后回车"));
            return;
        }
        let player = player.to_owned();
        #[cfg(target_os = "android")]
        std::thread::spawn(move || {
            if let Some(error) = api().and_then(|relay| (relay.join)(&room, &player)) {
                *NOTICE
                    .lock()
                    .unwrap_or_else(std::sync::PoisonError::into_inner) = Some(error);
            }
        });
    }

    /// Stops hosting or joining: the relay goes back to waiting, the VPN service closes.
    pub fn stop(&mut self) {
        self.notice = None;
        #[cfg(target_os = "android")]
        std::thread::spawn(|| {
            if let Some(relay) = api() {
                (relay.stop)();
            }
        });
    }

    /// Copies the room code to the clipboard, so it can be sent to the friend.
    pub fn copy(&mut self) {
        match &relay().room {
            Some(room) => {
                let room = room.clone();
                if let Some(relay) = api() {
                    (relay.clipboard)(&room);
                }
                self.notice = Some(format!("已复制：{room}"));
            }
            None => self.notice = Some("还没有房间号".to_owned()),
        }
    }
}

/// A string or number field of the relay's JSON, without pulling a parser into the page.
fn field<'a>(json: &'a str, key: &str) -> Option<&'a str> {
    let needle = format!("\"{key}\"");
    let mut from = 0;
    while let Some(at) = json[from..].find(&needle) {
        let mut rest = json[from + at + needle.len()..].trim_start();
        if let Some(after) = rest.strip_prefix(':') {
            rest = after.trim_start();
            if let Some(text) = rest.strip_prefix('"') {
                return text.split('"').next();
            }
            let end = rest
                .find(|c: char| c == ',' || c == '}')
                .unwrap_or(rest.len());
            return Some(rest[..end].trim());
        }
        from += at + needle.len();
    }
    None
}

/// The room code anywhere in the state: `U/` and the characters a code is made of.
fn find_room(json: &str) -> Option<String> {
    let at = json.find("U/")?;
    let code: String = json[at..]
        .chars()
        .take_while(|c| c.is_ascii_alphanumeric() || *c == '/' || *c == '-')
        .collect();
    (code.len() >= 8).then_some(code)
}
