// Shader WGSL unificado do Kodanima 2D/3D Studio.
// Garante paridade de pixels idênticos em:
// - Android: Vulkan / OpenGL ES 3.0+ (via ANGLE/wgpu)
// - Windows: DirectX 12 / Vulkan / OpenGL
// - Linux Debian: Vulkan (Mesa RADV/ANV/NVIDIA) / OpenGL

struct CompositeUniforms {
    viewport_size: vec2<f32>,
    canvas_size: vec2<f32>,
    pan_offset: vec2<f32>,
    zoom: f32,
    layer_opacity: f32,
    // 0=Normal, 1=Multiply, 2=Screen, 3=Overlay, 4=Add, 5=Darken, 6=Lighten
    blend_mode: u32,
    // 0=Color, 1=Grayscale (Rec.709), 2=Monochrome (1-bit Manga)
    expr_mode: u32,
    screentone_enabled: u32,
    screentone_lpi: f32,
    screentone_density: f32,
    _pad: f32,
};

@group(0) @binding(0) var<uniform> u: CompositeUniforms;
@group(0) @binding(1) var src_tex: texture_2d<f32>;
@group(0) @binding(2) var dst_tex: texture_2d<f32>;
@group(0) @binding(3) var samp: sampler;

struct VsOut {
    @builtin(position) pos: vec4<f32>,
    @location(0) uv: vec2<f32>,
};

@vertex
fn vs_main(@builtin(vertex_index) idx: u32) -> VsOut {
    var pos = array<vec2<f32>, 3>(
        vec2<f32>(-1.0, -1.0),
        vec2<f32>(3.0, -1.0),
        vec2<f32>(-1.0, 3.0)
    );
    let p = pos[idx];
    var out: VsOut;
    out.pos = vec4<f32>(p, 0.0, 1.0);
    out.uv = p * 0.5 + vec2<f32>(0.5, 0.5);
    out.uv.y = 1.0 - out.uv.y;
    return out;
}

fn apply_expression_color(rgb: vec3<f32>, mode: u32) -> vec3<f32> {
    if (mode == 1u) {
        let l = dot(rgb, vec3<f32>(0.2126, 0.7152, 0.0722));
        return vec3<f32>(l, l, l);
    }
    if (mode == 2u) {
        let l = dot(rgb, vec3<f32>(0.2126, 0.7152, 0.0722));
        let b = select(0.0, 1.0, l >= 0.5);
        return vec3<f32>(b, b, b);
    }
    return rgb;
}

fn blend_channel(d: f32, s: f32, mode: u32) -> f32 {
    switch (mode) {
        case 1u: { return d * s; }                                         // Multiply
        case 2u: { return 1.0 - (1.0 - d) * (1.0 - s); }                   // Screen
        case 3u: { return select(1.0 - 2.0 * (1.0 - d) * (1.0 - s), 2.0 * d * s, d < 0.5); } // Overlay
        case 4u: { return min(d + s, 1.0); }                               // Add (Glow)
        case 5u: { return min(d, s); }                                     // Darken
        case 6u: { return max(d, s); }                                     // Lighten
        default: { return s; }                                             // Normal
    }
}

fn eval_screentone(px: vec2<f32>, lpi: f32, density: f32) -> f32 {
    if (density <= 0.001) { return 0.0; }
    if (density >= 0.999) { return 1.0; }
    let cell = max(300.0 / clamp(lpi, 10.0, 120.0), 2.5);
    let ang = 0.78539816; // 45 deg
    let ca = cos(ang);
    let sa = sin(ang);
    let r = vec2<f32>(px.x * ca - px.y * sa, px.x * sa + px.y * ca);
    let local = fract(r / cell) - vec2<f32>(0.5, 0.5);
    let dist = length(local);
    let radius = sqrt(clamp(density, 0.0, 1.0) / 3.14159265) * 0.72;
    return select(0.0, 1.0, dist <= radius);
}

@fragment
fn fs_main(in: VsOut) -> @location(0) vec4<f32> {
    let dst = textureSample(dst_tex, samp, in.uv);
    var src = textureSample(src_tex, samp, in.uv);

    if (u.screentone_enabled == 1u) {
        let dot_mask = eval_screentone(in.uv * u.canvas_size, u.screentone_lpi, u.screentone_density);
        src.a = src.a * dot_mask;
    }

    let sa = src.a * clamp(u.layer_opacity, 0.0, 1.0);
    if (sa <= 0.0001) {
        return dst;
    }

    let srgb = apply_expression_color(src.rgb, u.expr_mode);
    let br = blend_channel(dst.r, srgb.r, u.blend_mode);
    let bg = blend_channel(dst.g, srgb.g, u.blend_mode);
    let bb = blend_channel(dst.b, srgb.b, u.blend_mode);

    let out_a = clamp(sa + dst.a * (1.0 - sa), 0.0, 1.0);
    let inv_a = 1.0 / max(out_a, 0.0001);
    let out_rgb = (vec3<f32>(br, bg, bb) * sa + dst.rgb * dst.a * (1.0 - sa)) * inv_a;
    return vec4<f32>(out_rgb, out_a);
}
