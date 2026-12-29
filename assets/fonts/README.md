# Fontes Embarcadas Opcionais (`assets/fonts/`)

O `crates/engine-ui/src/typography.rs` já garante **zero texto invisível** usando:
1. As fontes padrão embutidas do `egui` (`default_fonts`) como garantia universal.
2. Detecção automática de fontes do sistema operacional:
   - **Windows**: `Segoe UI`, `Arial`, `Consolas`, `Yu Gothic / MS Gothic`, `Malgun Gothic`
   - **Linux Debian**: `DejaVu Sans`, `Liberation Sans`, `Noto Sans`, `Ubuntu`, `Noto Sans CJK`
   - **Android**: `Roboto-Regular.ttf`, `DroidSans.ttf`

Para embarcar uma fonte própria (ex.: `Inter-Regular.ttf` ou `NotoSans-Regular.ttf`) diretamente no binário `.exe`/`.deb`:
1. Copie `KodanimaSans-Regular.ttf` para esta pasta.
2. Compile com `--features engine-ui/bundled-fonts`.
