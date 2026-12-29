# Ícones Vetoriais SVG Opcionais (`assets/icons/`)

O `crates/engine-ui/src/icons.rs` já rasteriza **42 ícones nítidos em qualquer DPI** via pintor vetorial procedural + atlas RGBA8 em memória, com tintura dinâmica conforme o tema e 5 estados (`Normal`, `Hover`, `Pressed`, `Active`, `Disabled`).

Para substituir ou adicionar ícones SVG externos:
1. Coloque arquivos `<icon_id>.svg` (ex.: `tool_pen.svg`, `logo_k.svg`, `action_import.svg`) nesta pasta.
2. Compile com `--features engine-ui/svg-icons` (habilita `usvg` + `resvg`).
