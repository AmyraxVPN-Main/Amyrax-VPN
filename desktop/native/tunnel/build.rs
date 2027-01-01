fn main() {
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() != Ok("windows") {
        return;
    }
    let folder = std::env::var("CARGO_MANIFEST_DIR").unwrap();
    println!("cargo:rerun-if-changed=amyrax-tunnel.res");
    println!("cargo:rustc-link-arg-bins={folder}\\amyrax-tunnel.res");
}