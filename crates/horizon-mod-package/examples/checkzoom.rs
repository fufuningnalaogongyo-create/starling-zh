fn main() {
    let p = std::env::args().nth(1).expect("a .hmod");
    let path = std::path::Path::new(&p);
    match horizon_mod_package::Package::read(path) {
        Ok(pkg) => println!(
            "read OK id={} name={} side={:?} wasm={} sha={}",
            pkg.manifest.id,
            pkg.manifest.name,
            pkg.manifest.side,
            pkg.manifest.wasm.is_some(),
            pkg.manifest.wasm.as_ref().map(|w| w.sha512().to_string()).unwrap_or_default()
        ),
        Err(e) => println!("read FAILED: {e}"),
    }
    match horizon_mod_package::Package::read_wasm(path) {
        Ok(b) => println!("read_wasm OK len={}", b.len()),
        Err(e) => println!("read_wasm FAILED: {e}"),
    }
}
