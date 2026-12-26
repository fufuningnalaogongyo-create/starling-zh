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
    /// The system keyboard, over the field's text: what the player finishes with (Done, Enter).
    pub ask_room: fn(&str) -> Option<String>,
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
/// The room code being typed: the field, wherever the page is drawn from.
static CODE: Mutex<String> = Mutex::new(String::new());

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

/// The room's address for Minecraft while the relay is connected: the relay forwards it to the
/// room's LAN port on this phone.
pub fn address(relay: &Relay) -> Option<String> {
    if !matches!(relay.state.as_str(), "host-ok" | "guest-ok") {
        return None;
    }
    relay.port.map(|port| format!("127.0.0.1:{port}"))
}

/// The name the room's entry has in the multiplayer list, as the pages call it.
const LIST_NAME: &str = "陶瓦联机";

/// Keep one entry for the room in `servers.dat`, at the bottom of the multiplayer list: a player
/// who connected a room finds it there and taps it, as the room screen's own address is only a
/// string to copy. The one before it goes, so a second room does not leave a dead entry behind.
fn remember(address: &str) {
    // The game folder: the launcher's own copy while the pages are up, the game's when it runs
    // from the folder the player picked. Both are tried, so a room made in either place is there.
    let mut folders = vec![std::env::current_dir().unwrap_or_default()];
    let private = crate::logging::private_home();
    if private != folders[0] {
        folders.push(private);
    }
    for folder in folders {
        let file = crate::multiplayer::servers_file(&folder.join("saves"));
        let _guard = horizon_protocol::servers::lock();
        let mut list = horizon_protocol::servers::load(&file);
        if list.iter().any(|s| s.name == LIST_NAME && s.ip == address) {
            continue;
        }
        list.retain(|s| s.name != LIST_NAME);
        list.push(horizon_protocol::servers::ServerEntry::new(
            LIST_NAME, address,
        ));
        match horizon_protocol::servers::save(&file, &list) {
            Ok(()) => log::info!("Horizon: the room is in the multiplayer list at {address}"),
            Err(e) => log::warn!("Horizon: the room is not in the multiplayer list: {e}"),
        }
    }
}

/// The room's entry in the multiplayer list follows the relay: added when a room connects, left
/// as it is while it stays the same one. Called from the page's own frames, so a player who never
/// taps the tab still finds the room listed once the panel was drawn.
pub fn follow_list() {
    static IN_LIST: Mutex<Option<String>> = Mutex::new(None);
    let address = address(&relay());
    let mut listed = IN_LIST
        .lock()
        .unwrap_or_else(std::sync::PoisonError::into_inner);
    if *listed != address {
        if let Some(address) = address.as_deref() {
            remember(address);
        }
        *listed = address;
    }
}

/// Terracotta's page: the code being typed, what the relay says, and the last refusal.
#[derive(Default)]
pub struct Terracotta {
    /// A refusal or confirmation to show under the buttons.
    pub notice: Option<String>,
    /// The in-game page's keypad is up: the room code is being typed.
    pub keypad: bool,
}

impl Terracotta {
    /// Takes the last refusal from the worker; both pages call this once a frame.
    pub fn tick(&mut self) {
        start_worker();
        follow_list();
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
        follow_list();
        let relay = relay();
        match relay.state.as_str() {
            "host-scanning" => "正在创建房间…".to_owned(),
            "host-starting" => "正在准备房间…".to_owned(),
            "host-ok" => match (&relay.room, relay.port) {
                (Some(room), Some(port)) => format!("作为房主等待 · {room} · 127.0.0.1:{port}"),
                (Some(room), None) => format!("作为房主等待 · {room}"),
                _ => "作为房主等待".to_owned(),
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

    /// The room code as it was typed or pasted: what the field shows, `U/` and all.
    pub fn code(&self) -> String {
        CODE
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner)
            .clone()
    }

    /// What the field draws: the code as it is, nothing added in front of it.
    pub fn field_text(&self) -> String {
        self.code()
    }

    /// The code as the relay wants it: `U/` in front of a bare code, as it always writes them.
    fn wire_code(&self) -> String {
        let code = self.code();
        if code.contains('/') {
            code
        } else {
            format!("U/{code}")
        }
    }

    /// Types into the room field with the system's own keyboard (the phone's), blocking the
    /// caller until it is done: the hub starts this off the UI thread.
    pub fn open_keyboard(&mut self) {
        // One dialog at a time: a second tap while it is up would answer for the first.
        static ASKING: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);
        if ASKING.swap(true, std::sync::atomic::Ordering::Relaxed) {
            return;
        }
        self.notice = None;
        let current = self.code();
        let Some(relay) = api() else {
            ASKING.store(false, std::sync::atomic::Ordering::Relaxed);
            return;
        };
        std::thread::spawn(move || {
            if let Some(text) = (relay.ask_room)(&current) {
                let typed = text.trim().to_owned();
                *CODE
                    .lock()
                    .unwrap_or_else(std::sync::PoisonError::into_inner) = typed;
            }
            ASKING.store(false, std::sync::atomic::Ordering::Relaxed);
        });
    }

    /// Types into the room field: a character appended, or the last one deleted.
    pub fn type_char(&mut self, ch: char) {
        let mut code = CODE
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner);
        if code.chars().count() >= 24 {
            return;
        }
        let upper = ch.to_ascii_uppercase();
        if upper.is_ascii_alphanumeric() || upper == '-' || upper == '/' {
            code.push(upper);
        }
    }

    pub fn backspace(&mut self) {
        CODE
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner)
            .pop();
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
        let room = self.wire_code();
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
