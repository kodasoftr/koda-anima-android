//! Per-frame UI Animation & Easing Engine (`desktop-ui::easing`).
//!
//! Mirrors the smooth panel slides, timeline collapse/expand, modal fade/scale,
//! and button hover/press feedback from the Android ChromeOS/Tablet interface.

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum EaseKind {
    Linear,
    EaseOutCubic,
    EaseInOutCubic,
    EaseOutQuart,
}

impl EaseKind {
    pub fn apply(&self, t: f32) -> f32 {
        let x = t.clamp(0.0, 1.0);
        match self {
            Self::Linear => x,
            Self::EaseOutCubic => 1.0 - (1.0 - x).powi(3),
            Self::EaseInOutCubic => {
                if x < 0.5 {
                    4.0 * x * x * x
                } else {
                    1.0 - (-2.0 * x + 2.0).powi(3) / 2.0
                }
            }
            Self::EaseOutQuart => 1.0 - (1.0 - x).powi(4),
        }
    }
}

/// Smoothly interpolates a single scalar (`0.0..=1.0`, pixel width, alpha, etc.) per frame.
#[derive(Debug, Clone, Copy)]
pub struct AnimatedValue {
    pub current: f32,
    start: f32,
    pub target: f32,
    elapsed: f32,
    duration: f32,
    ease: EaseKind,
}

impl AnimatedValue {
    pub fn new(initial: f32, duration_sec: f32, ease: EaseKind) -> Self {
        Self {
            current: initial,
            start: initial,
            target: initial,
            elapsed: duration_sec,
            duration: duration_sec.max(0.01),
            ease,
        }
    }

    pub fn set_target(&mut self, target: f32) {
        if (self.target - target).abs() > 1e-4 {
            self.start = self.current;
            self.target = target;
            self.elapsed = 0.0;
        }
    }

    /// Advances animation by `dt_sec`. Returns `true` if still animating (caller requests repaint).
    pub fn tick(&mut self, dt_sec: f32) -> bool {
        if self.elapsed >= self.duration {
            self.current = self.target;
            return false;
        }
        self.elapsed = (self.elapsed + dt_sec.max(0.0)).min(self.duration);
        let progress = self.ease.apply(self.elapsed / self.duration);
        self.current = self.start + (self.target - self.start) * progress;
        self.elapsed < self.duration
    }

    pub fn is_animating(&self) -> bool {
        self.elapsed < self.duration
    }
}

/// Centralized animation controller matching Android ChromeOS/Tablet studio transitions.
pub struct ChromeOsUiAnimations {
    pub left_dock: AnimatedValue,
    pub right_dock: AnimatedValue,
    pub timeline_open: AnimatedValue,
    pub modal_fade: AnimatedValue,
}

impl Default for ChromeOsUiAnimations {
    fn default() -> Self {
        Self {
            left_dock: AnimatedValue::new(1.0, 0.20, EaseKind::EaseOutCubic),
            right_dock: AnimatedValue::new(1.0, 0.20, EaseKind::EaseOutCubic),
            timeline_open: AnimatedValue::new(1.0, 0.22, EaseKind::EaseInOutCubic),
            modal_fade: AnimatedValue::new(0.0, 0.16, EaseKind::EaseOutQuart),
        }
    }
}

impl ChromeOsUiAnimations {
    pub fn tick_all(&mut self, dt_sec: f32, ctx: &egui::Context) {
        let mut active = false;
        active |= self.left_dock.tick(dt_sec);
        active |= self.right_dock.tick(dt_sec);
        active |= self.timeline_open.tick(dt_sec);
        active |= self.modal_fade.tick(dt_sec);
        if active {
            ctx.request_repaint();
        }
    }
}
