// Shader WGSL explícito para Atlas de Fontes e Ícones UI (RGBA8Unorm + Alpha Blending).
// Corrige definitivamente o bug de textos e ícones invisíveis no Windows (DX12/Vulkan/GL)
// e no Linux Debian (Vulkan/Mesa GL) garantindo amostragem straight-alpha e tintura via vertex color.

struct UiUniforms {
    screen_size: vec2<f32>,
    _pad: vec2<f32>,
};

@group(0) @binding(0) var<uniform> u: UiUniforms;
@group(0) @binding(1) var atlas_tex: texture_2d<f32>;
@group(0) @binding(2) var atlas_samp: sampler;

struct VsIn {
    @location(0) pos: vec2<f32>,
    @location(1) uv: vec2<f32>,
    @location(2) color: vec4<f32>,
};

struct VsOut {
    @builtin(position) clip_pos: vec4<f32>,
    @location(0) uv: vec2<f32>,
    @location(1) color: vec4<f32>,
};

@vertex
fn vs_main(in: VsIn) -> VsOut {
    let ndc_x = (in.pos.x / max(u.screen_size.x, 1.0)) * 2.0 - 1.0;
    let ndc_y = 1.0 - (in.pos.y / max(u.screen_size.y, 1.0)) * 2.0;
    var out: VsOut;
    out.clip_pos = vec4<f32>(ndc_x, ndc_y, 0.0, 1.0);
    out.uv = in.uv;
    out.color = in.color;
    return out;
}

@fragment
fn fs_main(in: VsOut) -> @location(0) vec4<f32> {
    let texel = textureSample(atlas_tex, atlas_samp, in.uv);
    // Tintura dinâmica preservando o canal alpha exato do glifo / ícone RGBA8Unorm.
    // O pipeline wgpu deve usar BlendState::ALPHA_BLENDING (SRC_ALPHA, ONE_MINUS_SRC_ALPHA).
    let rgb = texel.rgb * in.color.rgb;
    let alpha = texel.a * in.color.a;
    return vec4<f32>(rgb, alpha);
}
