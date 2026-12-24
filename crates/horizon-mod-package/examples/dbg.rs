fn main() {
    let path = std::env::args().nth(1).unwrap();
    let bytes = std::fs::read(&path).unwrap();
    println!("len={} magic={:?}", bytes.len(), &bytes[..4]);
    match wasmparser::Validator::new().validate_all(&bytes) {
        Ok(_) => println!("validate_all: OK"),
        Err(e) => println!("validate_all: ERR {e}"),
    }
    let mut n = 0;
    for payload in wasmparser::Parser::new(0).parse_all(&bytes) {
        match payload {
            Ok(wasmparser::Payload::Version { encoding, .. }) => println!("version {encoding:?}"),
            Ok(wasmparser::Payload::CustomSection(s)) => {
                println!("custom {:?} len={}", s.name(), s.data().len());
                if s.name() == "dylink.0" {
                    match s.as_known() {
                        wasmparser::KnownCustom::Dylink0(subs) => {
                            for sub in subs {
                                match sub {
                                    Ok(wasmparser::Dylink0Subsection::MemInfo(m)) => println!("  MemInfo {m:?}"),
                                    Ok(wasmparser::Dylink0Subsection::Needed(n)) => println!("  Needed {n:?}"),
                                    Ok(wasmparser::Dylink0Subsection::ExportInfo(e)) => println!("  ExportInfo {e:?}"),
                                    Ok(wasmparser::Dylink0Subsection::ImportInfo(i)) => {
                                        println!("  ImportInfo len={}", i.len());
                                        for x in i { println!("    {:?}", x); }
                                    }
                                    Ok(other) => println!("  other {other:?}"),
                                    Err(e) => println!("  sub err {e}"),
                                }
                            }
                        }
                        _ => println!("  as_known => other"),
                    }
                }
            }
            Ok(wasmparser::Payload::ImportSection(s)) => {
                println!("IMPORTS:");
                for imp in s.into_imports() {
                    match imp {
                        Ok(i) => println!("  {:?} {:?} {:?}", i.module, i.name, i.ty),
                        Err(e) => println!("  err {e}"),
                    }
                }
            }
            Ok(wasmparser::Payload::ExportSection(s)) => {
                let mut names = vec![];
                for e in s { match e { Ok(e) => names.push(format!("{}:{:?}", e.name, e.kind)), Err(e)=>names.push(format!("err {e}")) } }
                println!("EXPORTS ({}) : {:?}", names.len(), names);
            }
            Ok(other) => { n += 1; if let wasmparser::Payload::CodeSectionStart{ count, .. } = other { println!("code count {count}"); } }
            Err(e) => { println!("parse err at {e}"); break; }
        }
    }
    println!("other payloads {n}");
}
