//! Rust transcription of Android `SettingsScreen.kt`:
//! Mobile/PC mode, Device Profile, Auto-Scale, 5 workspace themes, 12 color themes,
//! Timeline Junior/Pro, Tablet pressure curve, 12 languages, Hardware Diagnostics
//! (DirectX 12/11 on Windows, Mesa/OpenGL/Vulkan on Linux Debian), Power Profile, Shortcuts.

use egui::{Align, Button, Frame, Layout, Margin, RichText, Rounding, Stroke, Vec2};
use kodanima_core::i18n::{build_catalog_for, SupportedLang};
use kodanima_core::module_orchestrator::{self, PowerProfileMode};

use crate::models::{
    AppPreferences, AppUiMode, DeviceProfileOverride, PowerProfile, PressureCurve,
    TimelineLayoutMode, WorkspaceUiTheme,
};
use crate::stylus::draw_pressure_curve_preview;
use crate::theme::{argb_to_color32, WorkspaceColors, KODANIMA_THEMES};

#[cfg(target_os = "windows")]
use crate::platform_windows::HardwareReport;
#[cfg(not(target_os = "windows"))]
use crate::platform_linux::HardwareReport;

pub enum SettingsAction {
    Back,
    ResetThreeWheels,
    OpenRustModules,
}

const LANGUAGES: [(&str, &str); 12] = [
    ("pt", "Português"),
    ("en", "English"),
    ("es", "Español"),
    ("ja", "日本語"),
    ("ko", "한국어"),
    ("fr", "Français"),
    ("de", "Deutsch"),
    ("zh", "中文"),
    ("ru", "Русский"),
    ("ar", "العربية"),
    ("hi", "हिन्दी"),
    ("it", "Italiano"),
];

pub fn show_settings(
    ctx: &egui::Context,
    prefs: &mut AppPreferences,
    colors: &WorkspaceColors,
    hw: &HardwareReport,
) -> Option<SettingsAction> {
    let mut action = None;
    let cat = build_catalog_for(SupportedLang::from_locale_tag(&prefs.language_code));
    let is_pt = prefs.language_code.starts_with("pt");

    egui::TopBottomPanel::top("settings_topbar")
        .exact_height(46.0)
        .frame(Frame::none().fill(colors.header).inner_margin(Margin::symmetric(12.0, 6.0)).stroke(Stroke::new(1.0, colors.border)))
        .show(ctx, |ui| {
            ui.horizontal_centered(|ui| {
                if ui.small_button(format!("← {}", cat.back)).clicked() {
                    action = Some(SettingsAction::Back);
                }
                ui.separator();
                ui.label(RichText::new(cat.settings).strong().size(16.0).color(colors.text));
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    ui.label(RichText::new(format!("{} • {}", hw.os_name, hw.active_backend)).size(11.5).color(colors.text_dim));
                });
            });
        });

    egui::CentralPanel::default()
        .frame(Frame::none().fill(colors.bg).inner_margin(Margin::same(18.0)))
        .show(ctx, |ui| {
            egui::ScrollArea::vertical().show(ui, |ui| {
                ui.columns(2, |cols| {
                    // --- Left Column ---
                    cols[0].group(|ui| {
                        ui.label(RichText::new("Modo de Interface & Dispositivo").strong().color(colors.text));
                        ui.horizontal(|ui| {
                            ui.selectable_value(&mut prefs.ui_mode, AppUiMode::Pc, "Modo PC / Desktop");
                            ui.selectable_value(&mut prefs.ui_mode, AppUiMode::Mobile, "Modo Mobile");
                        });
                        ui.add_space(6.0);
                        ui.label("Perfil de Tela:");
                        ui.horizontal_wrapped(|ui| {
                            for p in DeviceProfileOverride::all() {
                                let lbl = if is_pt { p.label_pt() } else { p.label_en() };
                                ui.selectable_value(&mut prefs.device_override, *p, lbl);
                            }
                        });
                        ui.add_space(6.0);
                        ui.checkbox(&mut prefs.auto_scale, "Escala automática");
                        ui.add(egui::Slider::new(&mut prefs.ui_scale, 0.58..=1.25).text("Escala UI"));
                        ui.horizontal(|ui| {
                            for (lbl, v) in [("58% TV", 0.58), ("75%", 0.75), ("90%", 0.90), ("100%", 1.0), ("115%", 1.15)] {
                                if ui.small_button(lbl).clicked() {
                                    prefs.auto_scale = false;
                                    prefs.ui_scale = v;
                                }
                            }
                        });
                    });

                    cols[0].add_space(10.0);
                    cols[0].group(|ui| {
                        ui.label(RichText::new("Modo de Estúdio (5 Interfaces)").strong().color(colors.text));
                        for ws in WorkspaceUiTheme::all() {
                            let sel = prefs.workspace_theme == *ws;
                            ui.horizontal(|ui| {
                                if ui.selectable_label(sel, RichText::new(ws.display_name()).strong()).clicked() {
                                    prefs.workspace_theme = *ws;
                                }
                                ui.label(RichText::new(ws.subtitle()).size(11.0).color(colors.text_dim));
                            });
                        }
                        ui.separator();
                        ui.horizontal(|ui| {
                            ui.label("Linha do tempo:");
                            ui.selectable_value(&mut prefs.timeline_layout, TimelineLayoutMode::Simple, "Simples");
                            ui.selectable_value(&mut prefs.timeline_layout, TimelineLayoutMode::Pro, "Pro");
                        });
                    });

                    cols[0].add_space(10.0);
                    cols[0].group(|ui| {
                        ui.label(RichText::new("12 Temas de Cores (Koda Anima)").strong().color(colors.text));
                        ui.horizontal_wrapped(|ui| {
                            for kt in &KODANIMA_THEMES {
                                let sel = prefs.theme_index == kt.index && prefs.custom_three_wheels.is_none();
                                let btn = Button::new(RichText::new(kt.name).size(11.5).color(argb_to_color32(kt.text)))
                                    .fill(argb_to_color32(kt.panel))
                                    .stroke(Stroke::new(if sel { 2.0 } else { 1.0 }, argb_to_color32(if sel { kt.accent } else { kt.bg })))
                                    .rounding(Rounding::same(6.0))
                                    .min_size(Vec2::new(132.0, 28.0));
                                if ui.add(btn).clicked() {
                                    prefs.theme_index = kt.index;
                                    prefs.custom_three_wheels = None;
                                }
                            }
                        });
                        if prefs.custom_three_wheels.is_some() {
                            ui.add_space(4.0);
                            if ui.button("Restaurar tema padrão (desativar 3 Rodas)").clicked() {
                                action = Some(SettingsAction::ResetThreeWheels);
                            }
                        }
                    });

                    // --- Right Column ---
                    cols[1].group(|ui| {
                        ui.label(RichText::new(cat.language_picker_title).strong().color(colors.text));
                        ui.horizontal_wrapped(|ui| {
                            for (code, label) in LANGUAGES {
                                let sel = prefs.language_code == code;
                                if ui.selectable_label(sel, format!("{} ({})", label, code)).clicked() {
                                    prefs.language_code = code.to_string();
                                }
                            }
                        });
                    });

                    cols[1].add_space(10.0);
                    cols[1].group(|ui| {
                        ui.label(RichText::new("Mesa Digitalizadora & Pressão").strong().color(colors.text));
                        ui.horizontal(|ui| {
                            ui.label("Curva:");
                            ui.selectable_value(&mut prefs.pressure_curve, PressureCurve::Linear, "Linear");
                            ui.selectable_value(&mut prefs.pressure_curve, PressureCurve::Soft, "Suave");
                            ui.selectable_value(&mut prefs.pressure_curve, PressureCurve::Hard, "Firme");
                        });
                        ui.horizontal(|ui| {
                            ui.label("Níveis:");
                            for lvl in [2048u32, 4096, 8192, 16384] {
                                ui.selectable_value(&mut prefs.pressure_levels, lvl, format!("{}", lvl));
                            }
                        });
                        ui.add_space(6.0);
                        draw_pressure_curve_preview(
                            ui,
                            prefs.pressure_curve,
                            0.62,
                            colors.accent,
                            colors.bg,
                            colors.border,
                        );
                        ui.label(
                            RichText::new("Detecta pressão real via Windows Ink / Wintab / XInput2 / Wayland com suavização por velocidade para mouse.")
                                .size(10.5)
                                .color(colors.text_dim),
                        );
                    });

                    cols[1].add_space(10.0);
                    cols[1].group(|ui| {
                        ui.label(RichText::new("Hardware & Aceleração Gráfica").strong().color(colors.accent));
                        ui.label(format!("SO: {} ({})", hw.os_name, hw.arch));
                        ui.label(format!("CPU: {} ({} threads)", hw.cpu_name, hw.cpu_cores));
                        if hw.ram_mb > 0 {
                            ui.label(format!("RAM: {} MB", hw.ram_mb));
                        }
                        ui.label(format!("GPU: {} [{}]", hw.gpu_name, hw.gpu_vendor));
                        ui.label(format!("Backend ativo: {}", hw.active_backend));
                        ui.label(format!(
                            "DX12: {} • DX11: {} • DX10: {} • DX9: {}",
                            yn(hw.directx12_available),
                            yn(hw.directx11_available),
                            yn(hw.directx10_available),
                            yn(hw.directx9_available),
                        ));
                        ui.label(format!(
                            "Vulkan: {} • OpenGL: {}",
                            yn(hw.vulkan_available),
                            yn(hw.opengl_available),
                        ));
                        if !hw.fallback_chain.is_empty() {
                            ui.label(
                                RichText::new(format!("Prioridade: {}", hw.fallback_chain.join(" → ")))
                                    .size(10.5)
                                    .color(colors.text_dim),
                            );
                        }
                        if let Some(ref m) = hw.mesa_driver {
                            ui.label(format!("Mesa: {}", m));
                        }
                        if let Some(ref icd) = hw.vulkan_icd {
                            ui.label(RichText::new(format!("ICD: {}", icd)).size(10.5).color(colors.text_dim));
                        }
                        ui.separator();
                        ui.label("Backend preferencial (aplicado ao reiniciar):");
                        ui.horizontal_wrapped(|ui| {
                            for b in ["AUTO", "DX12", "DX11", "DX10", "DX9", "VULKAN", "GL"] {
                                let sel = prefs.preferred_backend.eq_ignore_ascii_case(b);
                                if ui.selectable_label(sel, b).clicked() {
                                    prefs.preferred_backend = b.to_string();
                                }
                            }
                        });
                        ui.separator();
                        ui.label(RichText::new(cat.rust_modules_title).strong().color(colors.text));
                        let prev_pp = prefs.power_profile;
                        ui.horizontal(|ui| {
                            for pp in PowerProfile::all() {
                                ui.selectable_value(&mut prefs.power_profile, *pp, pp.label());
                            }
                        });
                        if prefs.power_profile != prev_pp {
                            let mode = match prefs.power_profile {
                                PowerProfile::Eco => PowerProfileMode::Eco,
                                PowerProfile::Normal => PowerProfileMode::Normal,
                                PowerProfile::Turbo => PowerProfileMode::Turbo,
                            };
                            module_orchestrator::set_power_profile(mode);
                        }
                        let snap = module_orchestrator::get_snapshot();
                        let active_mods = snap.modules.iter().filter(|m| m.enabled).count();
                        ui.horizontal(|ui| {
                            ui.label(
                                RichText::new(format!("Ativos: {}/7 módulos", active_mods))
                                    .size(11.0)
                                    .color(colors.accent),
                            );
                            if ui.small_button("Gerenciar Módulos Rust").clicked() {
                                action = Some(SettingsAction::OpenRustModules);
                            }
                        });
                        for n in &hw.notes {
                            ui.label(RichText::new(format!("• {}", n)).size(11.0).color(colors.text_dim));
                        }
                    });

                    cols[1].add_space(10.0);
                    cols[1].group(|ui| {
                        ui.label(RichText::new("Atalhos de Teclado").strong().color(colors.text));
                        ui.label(RichText::new("P Caneta • B Pincel • E Borracha • L Laço • G Balde • I Conta-gotas").size(11.5).color(colors.text_dim));
                        ui.label(RichText::new("Ctrl+Z Desfazer • Ctrl+Y Refazer • Espaço Play/Pause").size(11.5).color(colors.text_dim));
                        ui.label(RichText::new("F5 Estender quadro • F6 Novo keyframe • F7 Keyframe vazio").size(11.5).color(colors.text_dim));
                    });
                });
            });
        });

    action
}

fn yn(v: bool) -> &'static str {
    if v { "Sim" } else { "Não" }
}
