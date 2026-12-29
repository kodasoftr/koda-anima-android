fn main() {
    // Embeds Per-Monitor V2 DPI awareness manifest only when targeting MSVC Windows.
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows")
        && std::env::var("CARGO_CFG_TARGET_ENV").as_deref() == Ok("msvc")
    {
        let manifest = std::path::Path::new("kodanima.manifest");
        if manifest.exists() {
            println!("cargo:rerun-if-changed=kodanima.manifest");
            println!("cargo:rustc-link-arg=/MANIFEST:EMBED");
            println!("cargo:rustc-link-arg=/MANIFESTINPUT:{}", manifest.display());
        }
    }
}
