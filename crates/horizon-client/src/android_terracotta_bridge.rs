//! The activity's `TerracottaManager` over JNI: what the launcher's settings card and the in-game
//! hub's own tab call through [`crate::android_terracotta::Api`].
//!
//! The pages themselves live in the reusable library, which knows nothing of Android; this module
//! is the app's side of the agreement, installed once when the process starts (either role: the
//! launcher draws the settings card, the game draws the hub).

use crate::android::with_activity;
use jni::{
    objects::{JObject, JString, JValue},
};

/// A `()Ljava/lang/String;` method of the activity: `None` when it returned null or threw.
fn text_call(method: &str) -> Option<String> {
    with_activity(|env, activity| {
        let value = env
            .call_method(activity, method, "()Ljava/lang/String;", &[])?
            .l()?;
        if value.is_null() {
            return Ok(None);
        }
        let text: String = env.get_string(&JString::from(value))?.into();
        Ok(Some(text))
    })
    .flatten()
}

fn state() -> Option<String> {
    text_call("terracottaState")
}

fn host() -> Option<String> {
    text_call("terracottaHost")
}

fn join(room: &str, player: &str) -> Option<String> {
    with_activity(|env, activity| {
        let room = JObject::from(env.new_string(room)?);
        let player = JObject::from(env.new_string(player)?);
        let value = env
            .call_method(
                activity,
                "terracottaJoin",
                "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;",
                &[JValue::Object(&room), JValue::Object(&player)],
            )?
            .l()?;
        if value.is_null() {
            return Ok(None);
        }
        let text: String = env.get_string(&JString::from(value))?.into();
        Ok(Some(text))
    })
    .flatten()
}

fn stop() {
    let _ = with_activity(|env, activity| {
        env.call_method(activity, "terracottaStop", "()V", &[])
            .map(drop)
    });
}

/// The clipboard, as the launcher's own pages copy with (the room code goes to the friend).
fn clipboard(text: &str) {
    let _ = with_activity(|env, activity| {
        let name = JObject::from(env.new_string("clipboard")?);
        let service = env
            .call_method(
                activity,
                "getSystemService",
                "(Ljava/lang/String;)Ljava/lang/Object;",
                &[JValue::Object(&name)],
            )?
            .l()?;
        let label = JObject::from(env.new_string("Starling")?);
        let value = JObject::from(env.new_string(text)?);
        let clip = env
            .call_static_method(
                "android/content/ClipData",
                "newPlainText",
                "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Landroid/content/ClipData;",
                &[JValue::Object(&label), JValue::Object(&value)],
            )?
            .l()?;
        env.call_method(
            &service,
            "setPrimaryClip",
            "(Landroid/content/ClipData;)V",
            &[JValue::Object(&clip)],
        )
        .map(drop)
    });
}

/// The phone's own keyboard for the room code: shown over the editor, read until Done or Enter
/// (a hundred milliseconds at a time, off the UI thread).
fn ask_room(current: &str) -> Option<String> {
    use crate::ha_launcher::native_ime::{self, Key};
    native_ime::show(current);
    let mut answer = None;
    let mut last = current.to_owned();
    // A minute is longer than typing a room code takes; the field closing (Back) ends it too, and
    // what was typed then is what the player wanted.
    for _ in 0..600 {
        let text = native_ime::text();
        let keys = native_ime::take_keys();
        match text {
            Some(text) => {
                if keys
                    .iter()
                    .any(|key| matches!(key, Key::Enter | Key::Back))
                {
                    answer = Some(text);
                    break;
                }
                last = text;
            }
            None => {
                if last != current {
                    answer = Some(last);
                }
                break;
            }
        }
        std::thread::sleep(std::time::Duration::from_millis(100));
    }
    native_ime::hide();
    crate::android::claim_mirror(false);
    answer.map(|text| text.trim().to_owned())
}

/// Hand the pages the activity's relay. Called from `android::main`, before either page draws.
pub fn install() {
    crate::android_terracotta::install(crate::android_terracotta::Api {
        state,
        host,
        join,
        stop,
        clipboard,
        ask_room,
    });
}
