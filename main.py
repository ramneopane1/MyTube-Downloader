# SSL_FIX_V80: Fix Android urllib CERTIFICATE_VERIFY_FAILED for Instagram/direct downloads
# === FAST_YT_ENGINE_V179 ===
import re as _fyt_re, time as _fyt_time, threading as _fyt_th
_FYT_LOCK = _fyt_th.Lock()
_FYT_YDL = None
_FYT_INFO_CACHE = {}

class _FytSilentLog:
    def debug(self, msg): pass
    def warning(self, msg): pass
    def error(self, msg): pass

def _fyt_vid_from_url(u):
    m = _fyt_re.search(r'(?:v=|youtu\.be/|/shorts/|/live/)([A-Za-z0-9_-]{11})', str(u or ''))
    return m.group(1) if m else ""

def _fyt_make_opts():
    return {
        "quiet": True,
        "no_warnings": True,
        "noplaylist": True,
        "nocheckcertificate": True,
        "skip_download": True,
        "ignore_no_formats_error": True,
        "socket_timeout": 8,
        "retries": 0,
        "extractor_retries": 0,
        "logger": _FytSilentLog(),
        "extractor_args": {"youtube": {"skip": ["hls", "dash", "translated_subs"]}},
    }

def _fyt_get_warm_ydl():
    global _FYT_YDL
    if _FYT_YDL is None:
        import yt_dlp
        _FYT_YDL = yt_dlp.YoutubeDL(_fyt_make_opts())
    return _FYT_YDL

def _extract_yt_fast_reused_v179(url, force=False):
    global _FYT_YDL
    vid = _fyt_vid_from_url(url)
    now = _fyt_time.time()
    if vid and not force:
        hit = _FYT_INFO_CACHE.get(vid)
        if hit and now < hit[1]:
            return hit[0]
    with _FYT_LOCK:
        if vid and not force:
            hit = _FYT_INFO_CACHE.get(vid)
            if hit and _fyt_time.time() < hit[1]:
                return hit[0]
        _install_yt_auth_bot_retry_v302()
        try:
            ydl = _fyt_get_warm_ydl()
            info = ydl.extract_info(url, download=False)
        except Exception:
            _FYT_YDL = None
            ydl = _fyt_get_warm_ydl()
            info = ydl.extract_info(url, download=False)
        if vid and isinstance(info, dict) and info.get("formats"):
            if len(_FYT_INFO_CACHE) > 40:
                _FYT_INFO_CACHE.clear()
            _FYT_INFO_CACHE[vid] = (info, _fyt_time.time() + 600)
        return info

def _prewarm_ytdlp_v179():
    try:
        _fyt_time.sleep(1.2)
        with _FYT_LOCK:
            _fyt_get_warm_ydl()
    except Exception:
        pass

_fyt_th.Thread(target=_prewarm_ytdlp_v179, daemon=True).start()
# === END FAST_YT_ENGINE_V179 ===

import os, re, ssl, glob, json, time, shutil, threading, subprocess, urllib.request, certifi
from concurrent.futures import ThreadPoolExecutor
os.environ["SSL_CERT_FILE"] = certifi.where()
os.environ["REQUESTS_CA_BUNDLE"] = certifi.where()
try:
    ssl._create_default_https_context = lambda *a, **kw: ssl.create_default_context(cafile=certifi.where())
except Exception:
    pass

import yt_dlp
from kivy.app import App
from kivy.clock import Clock
from kivy.metrics import dp
from kivy.core.clipboard import Clipboard
from kivy.uix.boxlayout import BoxLayout
from kivy.uix.scrollview import ScrollView
from kivy.uix.label import Label
from kivy.uix.textinput import TextInput
from kivy.uix.button import Button
from kivy.uix.popup import Popup
from kivy.uix.image import AsyncImage
from kivy.utils import platform

ANDROID_READY = False
OVERLAY_READY = False
BRIDGE_READY = False
FileUtils = None
MediaScannerConnection = None
MediaStoreDownloads = None
ContentValues = None
FileInputStream = None
Uri = None
Settings = None
Toast = None
JString = None
JInteger = None
ShareBridge = None
DownloadServiceCls = None
BrowserSnifferCls = None

if platform == "android":
    try:
        from jnius import autoclass, cast, PythonJavaClass, java_method
        from android import activity
        from android.runnable import run_on_ui_thread
        from android.permissions import request_permissions, Permission
        PythonActivity = autoclass("org.kivy.android.PythonActivity")
        Intent = autoclass("android.content.Intent")
        PendingIntent = autoclass("android.app.PendingIntent")
        Context = autoclass("android.content.Context")
        Uri = autoclass("android.net.Uri")
        Settings = autoclass("android.provider.Settings")
        BuildVersion = autoclass("android.os.Build$VERSION")
        NotificationManager = autoclass("android.app.NotificationManager")
        NotificationBuilder = autoclass("android.app.Notification$Builder")
        NotificationChannel = autoclass("android.app.NotificationChannel")
        MediaExtractor = autoclass("android.media.MediaExtractor")
        MediaMuxer = autoclass("android.media.MediaMuxer")
        OutputFormat = autoclass("android.media.MediaMuxer$OutputFormat")
        BufferInfo = autoclass("android.media.MediaCodec$BufferInfo")
        ByteBuffer = autoclass("java.nio.ByteBuffer")
        MediaFormat = autoclass("android.media.MediaFormat")
        ContentValues = autoclass("android.content.ContentValues")
        FileInputStream = autoclass("java.io.FileInputStream")
        Toast = autoclass("android.widget.Toast")
        JString = autoclass("java.lang.String")
        JInteger = autoclass("java.lang.Integer")
        ANDROID_READY = True
    except Exception:
        ANDROID_READY = False

    if ANDROID_READY:
        try: MediaStoreDownloads = autoclass("android.provider.MediaStore$Downloads")
        except Exception: MediaStoreDownloads = None
        try: FileUtils = autoclass("android.os.FileUtils")
        except Exception: FileUtils = None
        try: MediaScannerConnection = autoclass("android.media.MediaScannerConnection")
        except Exception: MediaScannerConnection = None
        try:
            ShareBridge = autoclass("com.clipflowapps.clipflowsaver.ShareBridge")
            BRIDGE_READY = True
        except Exception:
            ShareBridge = None; BRIDGE_READY = False
        try: DownloadServiceCls = autoclass("com.clipflowapps.clipflowsaver.DownloadKeepAliveService")
        except Exception: DownloadServiceCls = None
        try: BrowserSnifferCls = autoclass("com.clipflowapps.clipflowsaver.BrowserSnifferActivity")
        except Exception: BrowserSnifferCls = None
        try:
            WindowManager = autoclass("android.view.WindowManager")
            WMLayoutParams = autoclass("android.view.WindowManager$LayoutParams")
            LinearLayout = autoclass("android.widget.LinearLayout")
            LinearLayoutParams = autoclass("android.widget.LinearLayout$LayoutParams")
            AndroidScrollView = autoclass("android.widget.ScrollView")
            AndroidTextView = autoclass("android.widget.TextView")
            AndroidButton = autoclass("android.widget.Button")
            Color = autoclass("android.graphics.Color")
            Typeface = autoclass("android.graphics.Typeface")
            GradientDrawable = autoclass("android.graphics.drawable.GradientDrawable")
            OVERLAY_READY = True
        except Exception:
            OVERLAY_READY = False


if OVERLAY_READY:
    class OverlayClickListener(PythonJavaClass):
        __javainterfaces__ = ["android/view/View$OnClickListener"]
        __javacontext__ = "app"
        def __init__(self, cb): super().__init__(); self.cb = cb
        @java_method("(Landroid/view/View;)V")
        def onClick(self, view):
            try:  # [v27.0_click_guard]
                try: self.cb()
                except Exception: pass


            except Exception:
                pass
if BRIDGE_READY:
    class PyShareListener(PythonJavaClass):
        __javainterfaces__ = ["com/clipflowapps/clipflowsaver/ShareUrlListener"]
        __javacontext__ = "app"
        def __init__(self, cb): super().__init__(); self.cb = cb
        @java_method("(Ljava/lang/String;)V")
        def onShareUrl(self, url):
            try: self.cb(str(url))
            except Exception: pass

    class PyBrowserListener(PythonJavaClass):
        __javainterfaces__ = ["com/clipflowapps/clipflowsaver/BrowserCommandListener"]
        __javacontext__ = "app"
        def __init__(self, cb): super().__init__(); self.cb = cb
        @java_method("(Ljava/lang/String;)V")
        def onBrowserCommand(self, payload):
            try: self.cb(str(payload))
            except Exception: pass


class DownloadCancelled(Exception): pass
class SilentLogger:
    def debug(self, msg): pass
    def warning(self, msg): pass
    def error(self, msg): pass


import math as _theme_math
from kivy.uix.widget import Widget as _ThemeWidgetBase
from kivy.properties import NumericProperty as _ThemeNumProp

def _is_android_system_dark():
    if not ANDROID_READY:
        return True
    try:
        act = PythonActivity.mActivity
        if act is not None:
            for ctx in (act, act.getApplicationContext()):
                if ctx is None:
                    continue
                try:
                    nm = int(ctx.getResources().getConfiguration().uiMode) & 0x30
                    if nm == 0x20:
                        return True
                    if nm == 0x10:
                        return False
                except Exception:
                    pass
    except Exception:
        pass
    try:
        ResCls = autoclass("android.content.res.Resources")
        nm = int(ResCls.getSystem().getConfiguration().uiMode) & 0x30
        if nm == 0x20:
            return True
        if nm == 0x10:
            return False
    except Exception:
        pass
    return True

def _sync_android_system_bars(is_light):
    if not ANDROID_READY:
        return
    try:
        from android.runnable import run_on_ui_thread
        @run_on_ui_thread
        def _apply_bars():
            try:
                act = PythonActivity.mActivity
                if act is None:
                    return
                w = act.getWindow()
                if w is None:
                    return
                ColorCls = autoclass("android.graphics.Color")
                bar_col = ColorCls.parseColor("#F5F6FA" if is_light else "#141414")
                w.addFlags(-2147483648)
                w.setStatusBarColor(bar_col)
                w.setNavigationBarColor(bar_col)
                sdk = int(autoclass("android.os.Build$VERSION").SDK_INT)
                if sdk >= 30:
                    ic = w.getInsetsController()
                    if ic is not None:
                        ic.setSystemBarsAppearance(0x18 if is_light else 0, 0x18)
                elif sdk >= 23:
                    dv = w.getDecorView()
                    if dv is not None:
                        vis = int(dv.getSystemUiVisibility())
                        flags = 0x2000 | (0x10 if sdk >= 26 else 0)
                        dv.setSystemUiVisibility((vis | flags) if is_light else (vis & ~flags))
            except Exception:
                pass
        _apply_bars()
    except Exception:
        pass


class ThemeCapsuleSwitch(_ThemeWidgetBase):
    """3-way landscape capsule switch: Left=Dark (Half Moon), Middle=System, Right=Light (Sun)."""
    MODES = ("dark", "system", "light")
    thumb_pos = _ThemeNumProp(1.0)

    def __init__(self, initial_mode="system", on_change=None, **kwargs):
        super().__init__(**kwargs)
        self._on_change = on_change
        self._mode = initial_mode if initial_mode in self.MODES else "system"
        self._is_light_ui = False
        self._anim = None
        self.thumb_pos = float(self.MODES.index(self._mode))
        self.bind(pos=self._redraw, size=self._redraw, thumb_pos=self._redraw)

    def set_mode(self, mode, is_light_ui=False, animate=True):
        if mode not in self.MODES:
            mode = "system"
        self._mode = mode
        self._is_light_ui = bool(is_light_ui)
        target = float(self.MODES.index(mode))
        try:
            if self._anim is not None:
                self._anim.cancel(self)
                self._anim = None
        except Exception:
            pass
        if animate:
            try:
                from kivy.animation import Animation
                self._anim = Animation(thumb_pos=target, duration=0.18, t="out_cubic")
                self._anim.start(self)
            except Exception:
                self.thumb_pos = target
        else:
            self.thumb_pos = target
        self._redraw()

    def _idx_from_x(self, tx):
        w = max(1.0, float(self.width))
        rel = (tx - float(self.x)) / w
        if rel < 1.0 / 3.0:
            return 0
        if rel < 2.0 / 3.0:
            return 1
        return 2

    def on_touch_down(self, touch):
        if not self.collide_point(*touch.pos):
            return super().on_touch_down(touch)
        touch.grab(self)
        try:
            if self._anim is not None:
                self._anim.cancel(self)
                self._anim = None
        except Exception:
            pass
        return True

    def on_touch_move(self, touch):
        if touch.grab_current is self:
            w = max(1.0, float(self.width))
            pad = dp(3)
            inner_w = max(1.0, w - pad * 2.0)
            slot_w = inner_w / 3.0
            rel = (float(touch.x) - float(self.x) - pad - slot_w * 0.5) / max(1.0, slot_w)
            self.thumb_pos = max(0.0, min(2.0, rel))
            return True
        return super().on_touch_move(touch)

    def on_touch_up(self, touch):
        if touch.grab_current is self:
            touch.ungrab(self)
            idx = self._idx_from_x(float(touch.x))
            new_mode = self.MODES[idx]
            changed = (new_mode != self._mode)
            self._mode = new_mode
            self.set_mode(new_mode, is_light_ui=self._is_light_ui, animate=True)
            if changed and callable(self._on_change):
                try:
                    self._on_change(new_mode)
                except Exception:
                    pass
            return True
        return super().on_touch_up(touch)

    @staticmethod
    def _crescent_mesh_data(cx, cy, r_outer):
        R = float(r_outer)
        ox, oy = cx + 0.42 * R, cy + 0.22 * R
        r2 = 0.86 * R
        dx, dy = ox - cx, oy - cy
        d = _theme_math.hypot(dx, dy)
        base_a = _theme_math.atan2(dy, dx)
        cos_a = max(-1.0, min(1.0, (R * R + d * d - r2 * r2) / (2.0 * R * d)))
        delta = _theme_math.acos(cos_a)
        a1 = base_a + delta
        a2 = base_a - delta + 2.0 * _theme_math.pi
        p1x, p1y = cx + R * _theme_math.cos(a1), cy + R * _theme_math.sin(a1)
        p2x, p2y = cx + R * _theme_math.cos(a2), cy + R * _theme_math.sin(a2)
        b1 = _theme_math.atan2(p1y - oy, p1x - ox) % (2.0 * _theme_math.pi)
        b2 = _theme_math.atan2(p2y - oy, p2x - ox) % (2.0 * _theme_math.pi)
        mid_t = (base_a + _theme_math.pi) % (2.0 * _theme_math.pi)
        ccw = (b2 - b1) % (2.0 * _theme_math.pi)
        if ((mid_t - b1) % (2.0 * _theme_math.pi)) <= ccw:
            ib1, ib2 = b1, b1 + ccw
        else:
            ib1, ib2 = b1, b1 - ((b1 - b2) % (2.0 * _theme_math.pi))
        steps = 18
        verts, indices = [], []
        for k in range(steps + 1):
            t = k / float(steps)
            ao = a1 + (a2 - a1) * t
            ai = ib1 + (ib2 - ib1) * t
            verts.extend([
                cx + R * _theme_math.cos(ao), cy + R * _theme_math.sin(ao), 0.0, 0.0,
                ox + r2 * _theme_math.cos(ai), oy + r2 * _theme_math.sin(ai), 0.0, 0.0,
            ])
            indices.extend([2 * k, 2 * k + 1])
        return verts, indices

    @staticmethod
    def _half_disc_mesh_data(cx, cy, r_in):
        steps = 16
        verts = [cx, cy, 0.0, 0.0]
        indices = [0]
        for k in range(steps + 1):
            ang = _theme_math.pi * 0.5 + _theme_math.pi * (k / float(steps))
            verts.extend([cx + r_in * _theme_math.cos(ang), cy + r_in * _theme_math.sin(ang), 0.0, 0.0])
            indices.append(k + 1)
        return verts, indices

    def _redraw(self, *_):
        if self.width < 10 or self.height < 10:
            return
        try:
            from kivy.graphics import Color, RoundedRectangle, Line, Ellipse, Mesh
            self.canvas.clear()
            x, y, w, h = float(self.x), float(self.y), float(self.width), float(self.height)
            rad = h * 0.5
            pad = dp(3)
            inner_w = max(6.0, w - pad * 2.0)
            slot_w = inner_w / 3.0
            th_h = max(6.0, h - pad * 2.0)
            th_w = max(th_h, slot_w)
            th_x = x + pad + (inner_w - th_w) * (float(self.thumb_pos) / 2.0)
            th_y = y + pad
            th_rad = th_h * 0.5

            is_light = self._is_light_ui
            track_bg = (0.88, 0.90, 0.94, 1) if is_light else (0.125, 0.135, 0.165, 1)
            track_bd = (0.76, 0.79, 0.85, 1) if is_light else (0.25, 0.27, 0.33, 1)

            if self._mode == "dark":
                thumb_bg = (0.20, 0.26, 0.40, 1)
                thumb_bd = (0.38, 0.48, 0.72, 0.85)
            elif self._mode == "light":
                thumb_bg = (1.0, 1.0, 1.0, 1)
                thumb_bd = (0.80, 0.83, 0.88, 1)
            else:
                _ac = getattr(self, "_accent_rgba", (0.976, 0.451, 0.086, 1))
                thumb_bg = _ac
                thumb_bd = (min(1.0, _ac[0] + 0.15), min(1.0, _ac[1] + 0.15), min(1.0, _ac[2] + 0.15), 0.72)

            inact_col = (0.42, 0.46, 0.54, 1) if is_light else (0.52, 0.55, 0.63, 1)
            moon_col = (0.99, 0.86, 0.30, 1) if self._mode == "dark" else inact_col
            sys_col  = (1.0, 1.0, 1.0, 1) if self._mode == "system" else inact_col
            sun_col  = (0.96, 0.56, 0.04, 1) if self._mode == "light" else inact_col

            cy = y + h * 0.5
            c0x = x + pad + slot_w * 0.5
            c1x = x + pad + slot_w * 1.5
            c2x = x + pad + slot_w * 2.5

            with self.canvas:
                Color(*track_bg)
                RoundedRectangle(pos=(x, y), size=(w, h), radius=[rad])
                Color(*track_bd)
                Line(rounded_rectangle=(x, y, w, h, rad), width=1.15)

                Color(*thumb_bg)
                RoundedRectangle(pos=(th_x, th_y), size=(th_w, th_h), radius=[th_rad])
                Color(*thumb_bd)
                Line(rounded_rectangle=(th_x, th_y, th_w, th_h, th_rad), width=1.0)

                # Left: Half Moon (Dark)
                Color(*moon_col)
                mv, mi = self._crescent_mesh_data(c0x, cy, dp(7.2))
                Mesh(vertices=mv, indices=mi, mode="triangle_strip")

                # Middle: System (Half-filled contrast circle)
                Color(*sys_col)
                sr = dp(6.6)
                Line(circle=(c1x, cy, sr), width=dp(1.4))
                sv, si = self._half_disc_mesh_data(c1x, cy, sr - dp(0.3))
                Mesh(vertices=sv, indices=si, mode="triangle_fan")

                # Right: Sun with 8 rays (Light)
                Color(*sun_col)
                core_r = dp(3.6)
                Ellipse(pos=(c2x - core_r, cy - core_r), size=(core_r * 2.0, core_r * 2.0))
                r_in = dp(5.3)
                r_out = dp(7.6)
                for k in range(8):
                    ang = k * (_theme_math.pi * 0.25)
                    ca, sa = _theme_math.cos(ang), _theme_math.sin(ang)
                    Line(
                        points=[c2x + r_in * ca, cy + r_in * sa, c2x + r_out * ca, cy + r_out * sa],
                        width=dp(1.35),
                        cap="round",
                    )
        except Exception:
            pass


_ACCENT_PRESETS = (
    ("orange", "#F97316", (0.976, 0.451, 0.086, 1.0), (0.82, 0.34, 0.04, 1.0), (1.0, 0.95, 0.90, 1.0), (0.17, 0.13, 0.10, 1.0)),
    ("blue", "#4285F4", (0.259, 0.522, 0.957, 1.0), (0.12, 0.36, 0.78, 1.0), (0.92, 0.95, 1.0, 1.0), (0.10, 0.14, 0.21, 1.0)),
    ("green", "#10B981", (0.063, 0.725, 0.506, 1.0), (0.04, 0.48, 0.33, 1.0), (0.91, 0.98, 0.95, 1.0), (0.09, 0.17, 0.14, 1.0)),
    ("purple", "#8B5CF6", (0.545, 0.361, 0.965, 1.0), (0.38, 0.20, 0.76, 1.0), (0.95, 0.93, 1.0, 1.0), (0.15, 0.11, 0.21, 1.0)),
    ("crimson", "#EF4444", (0.937, 0.267, 0.267, 1.0), (0.74, 0.14, 0.14, 1.0), (1.0, 0.93, 0.93, 1.0), (0.19, 0.10, 0.10, 1.0)),
)
_ACCENT_MAP = {p[0]: p for p in _ACCENT_PRESETS}


def _sync_java_theme_prefs(mode, accent):
    if not ANDROID_READY:
        return
    try:
        act = PythonActivity.mActivity
        if act is not None:
            autoclass("com.clipflowapps.clipflowsaver.ThemeSyncManager").save(act, str(mode), str(accent))
    except Exception:
        pass


def _load_java_theme_prefs():
    if not ANDROID_READY:
        return None, None
    try:
        act = PythonActivity.mActivity
        if act is not None:
            tsm = autoclass("com.clipflowapps.clipflowsaver.ThemeSyncManager")
            if bool(tsm.hasSaved(act)):
                m = str(tsm.getMode(act) or "system").strip().lower()
                a = str(tsm.getAccentKey(act) or "orange").strip().lower()
                if m not in ("dark", "system", "light"):
                    m = "system"
                if a not in _ACCENT_MAP:
                    a = "orange"
                return m, a
    except Exception:
        pass
    return None, None


def _get_android_files_dir():
    if not ANDROID_READY:
        return ""
    try:
        act = PythonActivity.mActivity
        if act is not None:
            fd = act.getFilesDir()
            if fd is not None:
                return str(fd.getAbsolutePath() or "")
    except Exception:
        pass
    return ""


class AccentPaletteBar(_ThemeWidgetBase):
    """Compact 5-dot accent colour picker synced across Home & native Android screens."""
    def __init__(self, initial_accent="orange", on_change=None, **kwargs):
        super().__init__(**kwargs)
        self._on_change = on_change
        self._accent = initial_accent if initial_accent in _ACCENT_MAP else "orange"
        self._is_light_ui = False
        self.bind(pos=self._redraw, size=self._redraw)

    def set_state(self, accent, is_light_ui=False):
        self._accent = accent if accent in _ACCENT_MAP else "orange"
        self._is_light_ui = bool(is_light_ui)
        self._redraw()

    def _dot_centers(self):
        n = len(_ACCENT_PRESETS)
        r = dp(8.2)
        gap = dp(10)
        total_w = n * (r * 2.0) + (n - 1) * gap
        start_x = float(self.right) - total_w + r - dp(3)
        cy = float(self.y) + float(self.height) * 0.5
        return [(start_x + i * (r * 2.0 + gap), cy, r, _ACCENT_PRESETS[i]) for i in range(n)]

    def on_touch_down(self, touch):
        if not self.collide_point(*touch.pos):
            return super().on_touch_down(touch)
        tx, ty = float(touch.x), float(touch.y)
        best, best_d = None, dp(18)
        for cx, cy, r, preset in self._dot_centers():
            d = _theme_math.hypot(tx - cx, ty - cy)
            if d < best_d:
                best_d, best = d, preset[0]
        if best is not None:
            if best != self._accent:
                self._accent = best
                self._redraw()
                if callable(self._on_change):
                    try:
                        self._on_change(best)
                    except Exception:
                        pass
            return True
        return super().on_touch_down(touch)

    def _redraw(self, *_):
        if self.width < 20 or self.height < 10:
            return
        try:
            from kivy.graphics import Color, Ellipse, Line
            self.canvas.clear()
            ring_col = (0.12, 0.14, 0.18, 1) if self._is_light_ui else (1.0, 1.0, 1.0, 1)
            with self.canvas:
                for cx, cy, r, preset in self._dot_centers():
                    key, _, rgba = preset[0], preset[1], preset[2]
                    is_sel = (key == self._accent)
                    dr = r * (1.08 if is_sel else 0.86)
                    Color(*rgba)
                    Ellipse(pos=(cx - dr, cy - dr), size=(dr * 2.0, dr * 2.0))
                    if is_sel:
                        Color(*ring_col)
                        Line(circle=(cx, cy, dr + dp(2.3)), width=dp(1.45))
        except Exception:
            pass


# --- MYTUBE_FLAGSHIP_UI_V266_START ---
try:
    from kivy.uix.button import Button as _FlagshipBtnBase
except Exception:
    _FlagshipBtnBase = _ThemeWidgetBase

class FlagshipTileCard(_FlagshipBtnBase):
    def __init__(self, card_title="", card_sub="", icon_kind="download", badge_rgb=(0.98, 0.45, 0.09), **kwargs):
        self._card_title = str(card_title or kwargs.get("text") or "")
        self._card_sub = str(card_sub or "")
        self._icon_kind = str(icon_kind or "download")
        self._badge_rgb = tuple(badge_rgb)
        self._is_light_ui = False
        self._card_bg = (0.086, 0.106, 0.149, 1.0)
        self._card_bg_down = (0.125, 0.155, 0.215, 1.0)
        self._card_border = (0.149, 0.180, 0.247, 1.0)
        self._title_col = (0.95, 0.96, 0.99, 1.0)
        self._sub_col = (0.58, 0.64, 0.72, 1.0)
        self._ui_ready = False
        self._tx = None

        kwargs.setdefault("text", self._card_title)
        kwargs["background_normal"] = ""
        kwargs["background_down"] = ""
        kwargs["background_disabled_normal"] = ""
        kwargs["background_color"] = (0, 0, 0, 0)
        kwargs["color"] = (0, 0, 0, 0)
        super().__init__(**kwargs)

        from kivy.uix.label import Label as _FlagshipLbl
        self._title_lbl = _FlagshipLbl(
            text=self._card_title,
            bold=True,
            font_size="14sp",
            halign="left",
            valign="middle",
            shorten=True,
            shorten_from="right",
            color=self._title_col,
        )
        self._sub_lbl = _FlagshipLbl(
            text=self._card_sub,
            font_size="11.2sp",
            halign="left",
            valign="middle",
            shorten=True,
            shorten_from="right",
            color=self._sub_col,
        )
        self.add_widget(self._title_lbl)
        self.add_widget(self._sub_lbl)
        self._ui_ready = True
        self.bind(pos=self._sync_pos_only, size=self._redraw_card, state=self._redraw_card)
        self._redraw_card()

    def on_color(self, inst, val):
        if getattr(self, "_ui_ready", False):
            try:
                if len(val) >= 4 and val[3] > 0.001:
                    self.color = (0, 0, 0, 0)
            except Exception:
                pass

    def on_text(self, inst, val):
        if getattr(self, "_ui_ready", False) and hasattr(self, "_title_lbl"):
            s = str(val or "").strip()
            if s:
                self._card_title = s
                self._title_lbl.text = s

    def set_subtitle(self, sub_txt):
        self._card_sub = str(sub_txt or "")
        if hasattr(self, "_sub_lbl"):
            self._sub_lbl.text = self._card_sub

    def apply_card_theme(self, is_light_ui=False, accent_rgba=None):
        self._is_light_ui = bool(is_light_ui)
        if self._is_light_ui:
            self._card_bg = (1.0, 1.0, 1.0, 1.0)
            self._card_bg_down = (0.94, 0.96, 0.99, 1.0)
            self._card_border = (0.87, 0.90, 0.94, 1.0)
            self._title_col = (0.06, 0.09, 0.16, 1.0)
            self._sub_col = (0.39, 0.45, 0.55, 1.0)
        else:
            self._card_bg = (0.086, 0.106, 0.149, 1.0)
            self._card_bg_down = (0.125, 0.155, 0.215, 1.0)
            self._card_border = (0.149, 0.180, 0.247, 1.0)
            self._title_col = (0.95, 0.96, 0.99, 1.0)
            self._sub_col = (0.58, 0.64, 0.72, 1.0)
        if self._icon_kind == "queue" and accent_rgba is not None:
            self._badge_rgb = (accent_rgba[0], accent_rgba[1], accent_rgba[2])
        self.color = (0, 0, 0, 0)
        self._title_lbl.color = self._title_col
        self._sub_lbl.color = self._sub_col
        self._redraw_card()

    def _draw_vector_icon(self, cx, cy, r, rgb):
        from kivy.graphics import Color, Line, Ellipse, RoundedRectangle, Triangle
        Color(rgb[0], rgb[1], rgb[2], 1.0)
        k = self._icon_kind
        if k == "music":
            Ellipse(pos=(cx - r * 0.62, cy - r * 0.62), size=(r * 0.56, r * 0.44))
            Line(points=[cx - r * 0.12, cy - r * 0.40, cx - r * 0.12, cy + r * 0.62, cx + r * 0.58, cy + r * 0.44], width=dp(1.75))
        elif k == "youtube":
            Line(circle=(cx, cy, r * 0.72), width=dp(1.5))
            Triangle(points=[cx - r * 0.24, cy - r * 0.34, cx - r * 0.24, cy + r * 0.34, cx + r * 0.38, cy])
        elif k == "browser":
            Line(circle=(cx, cy, r * 0.70), width=dp(1.45))
            Line(ellipse=(cx - r * 0.34, cy - r * 0.70, r * 0.68, r * 1.40), width=dp(1.2))
            Line(points=[cx - r * 0.68, cy, cx + r * 0.68, cy], width=dp(1.2))
        elif k == "downloads":
            RoundedRectangle(pos=(cx - r * 0.66, cy - r * 0.52), size=(r * 1.32, r * 0.90), radius=[dp(3)])
            RoundedRectangle(pos=(cx - r * 0.66, cy + r * 0.22), size=(r * 0.62, r * 0.34), radius=[dp(2.5)])
        elif k == "library":
            Line(rounded_rectangle=(cx - r * 0.65, cy - r * 0.50, r * 1.30, r * 1.00, dp(3)), width=dp(1.5))
            Triangle(points=[cx - r * 0.20, cy - r * 0.26, cx - r * 0.20, cy + r * 0.26, cx + r * 0.30, cy])
        elif k == "studio":
            for dx, h1, h2 in ((-0.45, -0.55, 0.55), (0.0, -0.30, 0.65), (0.45, -0.55, 0.25)):
                Line(points=[cx + r * dx, cy + r * h1, cx + r * dx, cy + r * h2], width=dp(1.9), cap="round")
        elif k == "whatsapp":
            Line(circle=(cx, cy, r * 0.68), width=dp(1.5))
            Line(points=[cx, cy + r * 0.32, cx, cy - r * 0.28], width=dp(1.6), cap="round")
            Line(points=[cx - r * 0.26, cy - r * 0.04, cx, cy - r * 0.30, cx + r * 0.26, cy - r * 0.04], width=dp(1.6), cap="round")
        elif k == "locker":
            Line(circle=(cx, cy + r * 0.22, r * 0.34, -90, 90), width=dp(1.6))
            RoundedRectangle(pos=(cx - r * 0.52, cy - r * 0.58), size=(r * 1.04, r * 0.80), radius=[dp(3.5)])
        elif k == "security":
            Line(points=[cx, cy + r * 0.72, cx + r * 0.60, cy + r * 0.42, cx + r * 0.50, cy - r * 0.25, cx, cy - r * 0.72, cx - r * 0.50, cy - r * 0.25, cx - r * 0.60, cy + r * 0.42, cx, cy + r * 0.72], width=dp(1.55))
            Line(points=[cx - r * 0.22, cy - r * 0.02, cx - r * 0.04, cy - r * 0.22, cx + r * 0.28, cy + r * 0.20], width=dp(1.6), cap="round")
        else:
            Line(points=[cx, cy + r * 0.55, cx, cy - r * 0.22], width=dp(1.75), cap="round")
            Line(points=[cx - r * 0.32, cy + r * 0.06, cx, cy - r * 0.26, cx + r * 0.32, cy + r * 0.06], width=dp(1.75), cap="round")
            Line(points=[cx - r * 0.55, cy - r * 0.52, cx + r * 0.55, cy - r * 0.52], width=dp(1.75), cap="round")

    def _sync_pos_only(self, *_):
        if not getattr(self, "_ui_ready", False):
            return
        try:
            if self._tx is not None:
                self._tx.xy = (float(self.x), float(self.y))
            pad_x = dp(13)
            pad_y = dp(11)
            self._title_lbl.pos = (float(self.x) + pad_x, float(self.y) + pad_y + dp(17))
            self._sub_lbl.pos = (float(self.x) + pad_x, float(self.y) + pad_y)
        except Exception:
            pass

    def _redraw_card(self, *_):
        if not getattr(self, "_ui_ready", False) or self.width < 20 or self.height < 20:
            return
        try:
            from kivy.graphics import Color, RoundedRectangle, Line, PushMatrix, PopMatrix, Translate
            self.canvas.before.clear()
            pad_x = dp(13)
            pad_y = dp(11)
            rad = dp(16)
            w = float(self.width)
            h = float(self.height)
            bg = self._card_bg_down if self.state == "down" else self._card_bg
            brgb = self._badge_rgb
            badge_bg_a = 0.14 if self._is_light_ui else 0.18
            badge_sz = dp(34)
            bx = pad_x
            by = h - pad_y - badge_sz

            with self.canvas.before:
                PushMatrix()
                self._tx = Translate(float(self.x), float(self.y))
                Color(*bg)
                RoundedRectangle(pos=(0, 0), size=(w, h), radius=[rad])
                Color(*self._card_border)
                Line(rounded_rectangle=(0, 0, max(1.0, w), max(1.0, h), rad), width=dp(1.05))
                Color(brgb[0], brgb[1], brgb[2], badge_bg_a)
                RoundedRectangle(pos=(bx, by), size=(badge_sz, badge_sz), radius=[dp(10)])
                self._draw_vector_icon(bx + badge_sz * 0.5, by + badge_sz * 0.5, badge_sz * 0.34, brgb)
                PopMatrix()

            inner_w = max(dp(40), w - pad_x * 2.0)
            self._title_lbl.size = (inner_w, dp(20))
            self._title_lbl.text_size = self._title_lbl.size
            self._sub_lbl.size = (inner_w, dp(16))
            self._sub_lbl.text_size = self._sub_lbl.size
            self._sync_pos_only()
        except Exception:
            pass


class FlagshipHeroBadge(_ThemeWidgetBase):
    def __init__(self, accent_rgba=(0.976, 0.451, 0.086, 1.0), is_light_ui=False, **kwargs):
        super().__init__(**kwargs)
        self._accent = accent_rgba
        self._is_light = bool(is_light_ui)
        self._tx = None
        self.bind(pos=self._sync_pos, size=self._redraw)

    def set_style(self, accent_rgba, is_light_ui=False):
        self._accent = accent_rgba
        self._is_light = bool(is_light_ui)
        self._redraw()

    def _sync_pos(self, *_):
        if self._tx is not None:
            self._tx.xy = (float(self.x), float(self.y))

    def _redraw(self, *_):
        if self.width < 12 or self.height < 12:
            return
        try:
            from kivy.graphics import Color, RoundedRectangle, Triangle, PushMatrix, PopMatrix, Translate
            self.canvas.clear()
            r, g, b = self._accent[0], self._accent[1], self._accent[2]
            w, h = float(self.width), float(self.height)
            cx, cy = w * 0.5, h * 0.5
            sz = min(w, h) * 0.32
            with self.canvas:
                PushMatrix()
                self._tx = Translate(float(self.x), float(self.y))
                Color(r, g, b, 0.14 if self._is_light else 0.20)
                RoundedRectangle(pos=(0, 0), size=(w, h), radius=[dp(11)])
                Color(r, g, b, 1.0)
                Triangle(points=[cx + sz * 0.15, cy + sz * 0.95, cx - sz * 0.65, cy - sz * 0.05, cx + sz * 0.08, cy - sz * 0.05])
                Triangle(points=[cx - sz * 0.15, cy - sz * 0.95, cx + sz * 0.65, cy + sz * 0.05, cx - sz * 0.08, cy + sz * 0.05])
                PopMatrix()
        except Exception:
            pass
# --- MYTUBE_FLAGSHIP_UI_V266_END ---


class LiveDownloadCard(_ThemeWidgetBase):
    """Per-download live progress card with accent bar and 1-tap individual cancel."""
    def __init__(self, job_id, title, status_txt, is_light_ui=False, accent_rgba=(0.976, 0.451, 0.086, 1.0), on_cancel=None, **kwargs):
        super().__init__(**kwargs)
        self.job_id = job_id
        self._title = str(title or "Downloading...")
        self._status = str(status_txt or "Starting...")
        self._is_light = bool(is_light_ui)
        self._accent = accent_rgba
        self._on_cancel = on_cancel
        self._pct = self._parse_pct(self._status)
        self._cancel_rect = (0.0, 0.0, 0.0, 0.0)

        self._title_lbl = Label(
            text=self._title[:48],
            halign="left",
            valign="middle",
            shorten=True,
            shorten_from="right",
            bold=True,
            font_size="12.5sp",
        )
        self._status_lbl = Label(
            text=self._status[:58],
            halign="left",
            valign="middle",
            shorten=True,
            shorten_from="right",
            font_size="11sp",
        )
        self.add_widget(self._title_lbl)
        self.add_widget(self._status_lbl)
        self.bind(pos=self._layout_and_draw, size=self._layout_and_draw)
        self._layout_and_draw()

    @staticmethod
    def _parse_pct(st):
        s = str(st or "")
        m = re.search(r"(\d+(?:\.\d+)?)\s*%", s)
        if m:
            try:
                return max(0.03, min(1.0, float(m.group(1)) / 100.0))
            except Exception:
                pass
        sl = s.lower()
        if any(k in sl for k in ("saving", "finaliz")):
            return 0.96
        if any(k in sl for k in ("merg", "mux", "convert", "mp3")):
            return 0.88
        if "audio" in sl:
            return 0.72
        return 0.14

    def update_state(self, title, status_txt, is_light_ui=False, accent_rgba=(0.976, 0.451, 0.086, 1.0)):
        self._title = str(title or "Downloading...")
        self._status = str(status_txt or "Starting...")
        self._is_light = bool(is_light_ui)
        self._accent = accent_rgba
        self._pct = self._parse_pct(self._status)
        self._title_lbl.text = self._title[:48]
        self._status_lbl.text = self._status[:58]
        self._layout_and_draw()

    def on_touch_down(self, touch):
        cx, cy, cw, ch = self._cancel_rect
        if cw > 0 and (cx - dp(6)) <= touch.x <= (cx + cw + dp(6)) and (cy - dp(6)) <= touch.y <= (cy + ch + dp(6)):
            if callable(self._on_cancel):
                try:
                    self._on_cancel(self.job_id)
                except Exception:
                    pass
            return True
        return super().on_touch_down(touch)

    def _layout_and_draw(self, *_):
        if self.width < 20 or self.height < 20:
            return
        try:
            from kivy.graphics import Color, RoundedRectangle, Line
            x, y, w, h = float(self.x), float(self.y), float(self.width), float(self.height)
            pad_x = dp(11)
            btn_sz = dp(26)
            btn_x = x + w - pad_x - btn_sz
            btn_y = y + h - dp(9) - btn_sz
            self._cancel_rect = (btn_x, btn_y, btn_sz, btn_sz)

            text_w = max(dp(40), btn_x - (x + pad_x) - dp(8))
            self._title_lbl.pos = (x + pad_x, y + h - dp(25))
            self._title_lbl.size = (text_w, dp(19))
            self._title_lbl.text_size = self._title_lbl.size
            self._title_lbl.color = (0.10, 0.12, 0.16, 1) if self._is_light else (0.96, 0.97, 0.99, 1)

            self._status_lbl.pos = (x + pad_x, y + dp(18))
            self._status_lbl.size = (text_w, dp(16))
            self._status_lbl.text_size = self._status_lbl.size
            self._status_lbl.color = (0.34, 0.39, 0.48, 1) if self._is_light else (0.68, 0.73, 0.80, 1)

            card_bg = (1.0, 1.0, 1.0, 1) if self._is_light else (0.125, 0.145, 0.185, 1)
            card_bd = (self._accent[0], self._accent[1], self._accent[2], 0.45)
            track_bg = (0.89, 0.91, 0.95, 1) if self._is_light else (0.20, 0.23, 0.29, 1)
            can_bg = (1.0, 0.91, 0.91, 1) if self._is_light else (0.30, 0.14, 0.14, 1)
            can_fg = (0.82, 0.16, 0.16, 1) if self._is_light else (0.98, 0.62, 0.62, 1)

            bar_x = x + pad_x
            bar_y = y + dp(8)
            bar_w = max(dp(20), w - pad_x * 2.0)
            bar_h = dp(5.5)
            fill_w = max(bar_h, bar_w * self._pct)

            self.canvas.before.clear()
            with self.canvas.before:
                Color(*card_bg)
                RoundedRectangle(pos=(x, y), size=(w, h), radius=[dp(12)])
                Color(*card_bd)
                Line(rounded_rectangle=(x, y, w, h, dp(12)), width=1.1)

                Color(*track_bg)
                RoundedRectangle(pos=(bar_x, bar_y), size=(bar_w, bar_h), radius=[bar_h * 0.5])
                Color(*self._accent)
                RoundedRectangle(pos=(bar_x, bar_y), size=(fill_w, bar_h), radius=[bar_h * 0.5])

                Color(*can_bg)
                RoundedRectangle(pos=(btn_x, btn_y), size=(btn_sz, btn_sz), radius=[btn_sz * 0.5])
                Color(*can_fg)
                cx_m = btn_x + btn_sz * 0.5
                cy_m = btn_y + btn_sz * 0.5
                d_x = dp(4.3)
                Line(points=[cx_m - d_x, cy_m - d_x, cx_m + d_x, cy_m + d_x], width=dp(1.5), cap="round")
                Line(points=[cx_m - d_x, cy_m + d_x, cx_m + d_x, cy_m - d_x], width=dp(1.5), cap="round")
        except Exception:
            pass


class ScrollSafeButton(Button):
    def on_touch_up(self, touch):
        try:
            if touch.grab_current == self:
                if abs(touch.y - getattr(touch, "oy", touch.y)) > dp(12) or abs(touch.x - getattr(touch, "ox", touch.x)) > dp(12):
                    self.state = "normal"; touch.ungrab(self); return True
        except Exception: pass
        return super().on_touch_up(touch)


def build_strict_ssl_context():
    return ssl.create_default_context(cafile=certifi.where())


def get_app_context():
    if not ANDROID_READY: return None
    try:
        mActivity = PythonActivity.mActivity
        if mActivity: return mActivity.getApplicationContext()
    except Exception: pass
    return None


def show_toast(msg):
    if not (ANDROID_READY and Toast is not None and JString is not None): return
    @run_on_ui_thread
    def _t():
        try:
            ctx = get_app_context()
            if ctx: Toast.makeText(ctx, JString(str(msg)), Toast.LENGTH_SHORT).show()
        except Exception: pass
    _t()


def can_draw_overlays():
    if not (ANDROID_READY and OVERLAY_READY and Settings is not None): return False
    try:
        ctx = get_app_context()
        return bool(Settings.canDrawOverlays(ctx)) if ctx else False
    except Exception: return False


def open_overlay_permission_settings():
    if not (ANDROID_READY and Settings is not None): return
    try:
        mActivity = PythonActivity.mActivity
        if not mActivity: return
        intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + str(mActivity.getPackageName())))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        mActivity.startActivity(intent)
    except Exception: pass


_CLOUD_UA_V217 = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

def _cloud_base_domain_v217(url_or_host):
    s = str(url_or_host or "").strip()
    if not s:
        return ""
    if "://" in s:
        try:
            from urllib.parse import urlparse
            h = (urlparse(s).hostname or "").lower()
        except Exception:
            h = ""
    else:
        h = s.lower().split(":", 1)[0].strip(".")
    if not h:
        return ""
    parts = h.split(".")
    if len(parts) >= 2:
        return ".".join(parts[-2:])
    return h

def _is_safe_public_https_v217(url):
    try:
        import ipaddress
        from urllib.parse import urlparse
        p = urlparse(str(url or "").strip())
        if p.scheme != "https" or not p.hostname:
            return False
        h = p.hostname.lower()
        if h == "localhost" or h.endswith(".local"):
            return False
        try:
            ip = ipaddress.ip_address(h)
            if ip.is_private or ip.is_loopback or ip.is_link_local or ip.is_reserved or ip.is_multicast:
                return False
        except ValueError:
            pass
        return True
    except Exception:
        return False

class _CloudSafeRedirectV217(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if not _is_safe_public_https_v217(newurl):
            raise urllib.error.HTTPError(newurl, code, "Blocked unsafe redirect", headers, fp)
        new_req = super().redirect_request(req, fp, code, msg, headers, newurl)
        if new_req is not None:
            if _cloud_base_domain_v217(req.full_url) != _cloud_base_domain_v217(new_req.full_url):
                for hk in list(new_req.headers.keys()):
                    if hk.lower() in ("cookie", "authorization"):
                        new_req.headers.pop(hk, None)
                for hk in list(new_req.unredirected_hdrs.keys()):
                    if hk.lower() in ("cookie", "authorization"):
                        new_req.unredirected_hdrs.pop(hk, None)
        return new_req

def _get_saved_cloud_cookie_v217(url):
    if not _is_safe_public_https_v217(url):
        return ""
    bd = _cloud_base_domain_v217(url)
    if not bd:
        return ""
    ck = ""
    try:
        if BrowserSnifferCls is not None and ANDROID_READY:
            act = PythonActivity.mActivity if "PythonActivity" in globals() else None
            if act is not None and hasattr(BrowserSnifferCls, "getSavedCloudCookieForDomain"):
                val = str(BrowserSnifferCls.getSavedCloudCookieForDomain(act, bd) or "").strip()
                if val:
                    ck = val
    except Exception:
        pass
    if not ck:
        try:
            CM = autoclass("android.webkit.CookieManager")
            val = str(CM.getInstance().getCookie(str(url or "")) or "").strip()
            if val:
                ck = val
        except Exception:
            pass
    return ck

def _cloud_ext_from_name_v217(name, fallback="mp4"):
    s = str(name or "").lower().split("?", 1)[0].strip()
    if "." in s:
        e = re.sub(r"[^a-z0-9]", "", s.rsplit(".", 1)[-1])[:8]
        if e in ("m4", "m4b", "m4r"):
            return "m4a"
        if e in ("mp4", "mkv", "webm", "mov", "m4v", "avi", "mp3", "m4a", "aac", "opus", "wav", "ogg", "flac", "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "pdf", "zip", "rar", "7z", "apk", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "epub", "tar", "gz"):
            return e
    return fallback

def _cloud_kind_for_ext_v217(ext):
    e = str(ext or "").lower()
    if e in ("mp4", "mkv", "webm", "mov", "m4v", "avi"):
        return "video"
    if e in ("mp3", "m4a", "m4", "m4b", "m4r", "aac", "opus", "wav", "ogg", "flac"):
        return "audio"
    if e in ("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic"):
        return "photo"
    return "file"

def _probe_cloud_media_v217(target_url, hdrs, want_hls=False, timeout=5):
    u = str(target_url or "").strip()
    if u.startswith("http://"):
        u = "https://" + u[7:]
    if not _is_safe_public_https_v217(u):
        return "", False, 0, False
    ctx = build_strict_ssl_context()
    opener = urllib.request.build_opener(
        urllib.request.HTTPSHandler(context=ctx),
        _CloudSafeRedirectV217(),
    )
    req_h = {hk: hv for hk, hv in dict(hdrs or {}).items() if hk and hv}
    req_h.setdefault("User-Agent", _CLOUD_UA_V217)
    req_h["Range"] = "bytes=0-2047"
    try:
        req = urllib.request.Request(u, headers=req_h, method="GET")
        with opener.open(req, timeout=timeout) as r:
            st = int(getattr(r, "status", 200) or 200)
            if st not in (200, 206):
                return "", False, 0, False
            final_u = str(r.geturl() or u)
            if not _is_safe_public_https_v217(final_u):
                return "", False, 0, False
            ct = str(r.headers.get("Content-Type") or "").lower()
            sample = r.read(2048)
            cr = str(r.headers.get("Content-Range") or "")
            sz = 0
            if "/" in cr:
                tot = cr.rsplit("/", 1)[-1].strip()
                if tot.isdigit():
                    sz = int(tot)
            if sz <= 0:
                cl = str(r.headers.get("Content-Length") or "")
                if cl.isdigit() and st == 200:
                    sz = int(cl)
            head_txt = sample[:256].decode("utf-8", "ignore").lstrip()
            same_bd = (_cloud_base_domain_v217(u) == _cloud_base_domain_v217(final_u))
            has_ck = ("cookie" in {k.lower() for k in req_h})
            if want_hls or "mpegurl" in ct or ".m3u8" in final_u.lower():
                if head_txt.startswith("#EXTM3U"):
                    return final_u, True, sz, bool(same_bd and has_ck)
                return "", False, 0, False
            if ct.startswith("text/html") or head_txt.lower().startswith(("<!doctype html", "<html")):
                return "", False, 0, False
            return final_u, False, sz, bool(same_bd and has_ck)
    except Exception:
        return "", False, 0, False

def _merge_cookie_hdr_v217(base_ck, cj, target_host):
    parts = {}
    for seg in str(base_ck or "").split(";"):
        if "=" in seg:
            k, v = seg.split("=", 1)
            k = k.strip()
            if k:
                parts[k] = v.strip()
    t_bd = _cloud_base_domain_v217(target_host)
    try:
        for c in cj:
            cd = _cloud_base_domain_v217(str(getattr(c, "domain", "") or ""))
            if cd and t_bd and cd != t_bd:
                continue
            if c.name and c.value is not None:
                parts[str(c.name)] = str(c.value)
    except Exception:
        pass
    return "; ".join(f"{k}={v}" for k, v in parts.items())

def _extract_terabox_public_v217(url, base_hdrs):
    import http.cookiejar
    from urllib.parse import urlparse, parse_qs, urlencode
    if url.startswith("http://"):
        url = "https://" + url[7:]
    if not _is_safe_public_https_v217(url):
        return None
    cj = http.cookiejar.CookieJar()
    ctx = build_strict_ssl_context()
    opener = urllib.request.build_opener(
        urllib.request.HTTPSHandler(context=ctx),
        urllib.request.HTTPCookieProcessor(cj),
        _CloudSafeRedirectV217(),
    )
    saved_ck = str((base_hdrs or {}).get("Cookie") or "") or _get_saved_cloud_cookie_v217(url)
    ua = str((base_hdrs or {}).get("User-Agent") or _CLOUD_UA_V217)
    hdrs = {
        "User-Agent": ua,
        "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language": "en-US,en;q=0.9",
    }
    if saved_ck:
        hdrs["Cookie"] = saved_ck
    try:
        req = urllib.request.Request(url, headers=hdrs, method="GET")
        with opener.open(req, timeout=8) as resp:
            final_url = str(resp.geturl() or url)
            html = resp.read(750000).decode("utf-8", "ignore")
    except Exception:
        return None
    if not html or not _is_safe_public_https_v217(final_url):
        return None

    parsed_f = urlparse(final_url)
    host = (parsed_f.hostname or "").lower()
    if _cloud_share_kind(final_url) != "TeraBox":
        return None
    qs = parse_qs(parsed_f.query)
    surl_cands = []
    if qs.get("surl") and qs["surl"][0]:
        surl_cands.append(qs["surl"][0].strip())
    m_path = re.search(r"/s/([A-Za-z0-9_-]+)", parsed_f.path or "")
    if m_path:
        raw_s = m_path.group(1)
        if raw_s.startswith("1") and len(raw_s) > 4:
            surl_cands.append(raw_s[1:])
        surl_cands.append(raw_s)
    m_s2 = re.search(r'["\']surl["\']\s*:\s*["\']([A-Za-z0-9_-]+)["\']', html)
    if m_s2:
        surl_cands.append(m_s2.group(1))
    seen_s = []
    seen_s1 = []
    for sc in surl_cands:
        sc = str(sc or "").strip()
        if not sc:
            continue
        bare = sc[1:] if (sc.startswith("1") and len(sc) > 8) else sc
        pref = sc if sc.startswith("1") else ("1" + sc)
        if bare and bare not in seen_s:
            seen_s.append(bare)
        if sc not in seen_s:
            seen_s.append(sc)
        if pref and pref not in seen_s1:
            seen_s1.append(pref)
        if sc not in seen_s1:
            seen_s1.append(sc)
    if not seen_s and not seen_s1:
        return None

    js_token = ""
    for pat in (
        r'fn%28%22([A-Fa-f0-9]{24,})%22%29',
        r'["\']jsToken["\']\s*:\s*["\']([A-Fa-f0-9]{24,})["\']',
        r'jsToken\s*=\s*["\']([A-Za-z0-9_-]{20,})["\']',
        r'decodeURIComponent\([`"\']fn%28%22([^%]+)%22%29',
    ):
        mt = re.search(pat, html)
        if mt:
            js_token = mt.group(1).strip()
            break
    dp_logid = ""
    m_dp = re.search(r'["\']dp-logid["\']\s*:\s*["\']([^"\']+)["\']', html)
    if not m_dp:
        m_dp = re.search(r'dp-logid["\']?\s*[:=]\s*["\']?([0-9]{8,})', html)
    if m_dp:
        dp_logid = m_dp.group(1).strip()

    host_ck = saved_ck if (_cloud_base_domain_v217(url) == _cloud_base_domain_v217(final_url)) else _get_saved_cloud_cookie_v217(final_url)
    merged_ck = _merge_cookie_hdr_v217(host_ck, cj, host)
    api_hdrs = {
        "User-Agent": ua,
        "Referer": final_url,
        "Accept": "application/json, text/plain, */*",
        "Accept-Language": "en-US,en;q=0.9",
        "X-Requested-With": "XMLHttpRequest",
    }
    if merged_ck:
        api_hdrs["Cookie"] = merged_ck

    api_hosts = [host]
    for _fh in ("www.1024terabox.com", "www.terabox.com"):
        if _fh not in api_hosts:
            api_hosts.append(_fh)

    def _call_shorturlinfo(surl_val, dir_path=None):
        p = {
            "app_id": "250528",
            "web": "1",
            "channel": "dubox",
            "clienttype": "0",
            "shorturl": surl_val,
        }
        if dir_path:
            p["dir"] = dir_path
            p["page"] = "1"
            p["num"] = "20"
        else:
            p["root"] = "1"
        for _ah in api_hosts:
            api_url = f"https://{_ah}/api/shorturlinfo?" + urlencode(p)
            try:
                r_obj = urllib.request.Request(api_url, headers=api_hdrs, method="GET")
                with opener.open(r_obj, timeout=7) as rr:
                    raw_j = rr.read(500000).decode("utf-8", "ignore")
                data = json.loads(raw_j)
                if isinstance(data, dict) and int(data.get("errno", -1)) == 0:
                    return data
            except Exception:
                continue
        return None

    def _call_list(surl_val, dir_path=None):
        p = {
            "app_id": "250528",
            "web": "1",
            "channel": "dubox",
            "clienttype": "0",
            "shorturl": surl_val,
        }
        if js_token:
            p["jsToken"] = js_token
        if dir_path:
            p["dir"] = dir_path
            p["page"] = "1"
            p["num"] = "20"
        else:
            p["root"] = "1"
        for _ah in api_hosts:
            api_url = f"https://{_ah}/share/list?" + urlencode(p)
            try:
                r_obj = urllib.request.Request(api_url, headers=api_hdrs, method="GET")
                with opener.open(r_obj, timeout=7) as rr:
                    raw_j = rr.read(500000).decode("utf-8", "ignore")
                data = json.loads(raw_j)
                if isinstance(data, dict) and int(data.get("errno", -1)) == 0:
                    return data
            except Exception:
                continue
        return None

    jdata = None
    used_surl = ""
    used_surl1 = ""
    for sc1 in seen_s1[:3]:
        sinfo = _call_shorturlinfo(sc1, None)
        if sinfo and sinfo.get("list"):
            jdata = sinfo
            used_surl1 = sc1
            used_surl = sc1[1:] if (sc1.startswith("1") and len(sc1) > 8) else sc1
            break
    if not jdata or not jdata.get("list"):
        for sc in seen_s[:3]:
            ldata = _call_list(sc, None)
            if ldata and ldata.get("list"):
                jdata = ldata
                used_surl = sc
                break
        if jdata and not jdata.get("sign"):
            for sc1 in seen_s1[:2]:
                sinfo = _call_shorturlinfo(sc1, None)
                if sinfo:
                    used_surl1 = sc1
                    for _mk in ("shareid", "share_id", "uk", "sign", "timestamp"):
                        if sinfo.get(_mk) and not jdata.get(_mk):
                            jdata[_mk] = sinfo.get(_mk)
                    break
    if not jdata or not jdata.get("list"):
        return None

    items_raw = list(jdata.get("list") or [])
    shareid = str(jdata.get("share_id") or jdata.get("shareid") or "")
    uk = str(jdata.get("uk") or "")
    sign = str(jdata.get("sign") or "")
    ts_val = str(jdata.get("timestamp") or "")
    if not shareid:
        m_sh = re.search(r'["\'](?:share_id|shareid)["\']\s*:\s*["\']?([0-9]{4,})["\']?', html)
        if m_sh: shareid = m_sh.group(1)
    if not uk:
        m_uk = re.search(r'["\']uk["\']\s*:\s*["\']?([0-9]{4,})["\']?', html)
        if m_uk: uk = m_uk.group(1)
    if not sign:
        m_sg = re.search(r'["\']sign["\']\s*:\s*["\']([A-Za-z0-9+/=_-]{16,})["\']', html)
        if m_sg: sign = m_sg.group(1)
    if not ts_val:
        m_ts = re.search(r'["\']timestamp["\']\s*:\s*["\']?([0-9]{9,12})["\']?', html)
        if m_ts: ts_val = m_ts.group(1)

    if len(items_raw) == 1 and str(items_raw[0].get("isdir") or "0") == "1" and items_raw[0].get("path"):
        _sub_p = str(items_raw[0]["path"])
        sub = _call_shorturlinfo(used_surl1, _sub_p) if used_surl1 else None
        if not (sub and sub.get("list")):
            sub = _call_list(used_surl, _sub_p)
        if sub and sub.get("list"):
            items_raw = list(sub.get("list") or [])

    files = [x for x in items_raw if isinstance(x, dict) and str(x.get("isdir") or "0") != "1"]
    if not files:
        return None

    probe_hdrs = {"User-Agent": ua, "Referer": final_url}
    latest_ck = _merge_cookie_hdr_v217(merged_ck, cj, host)
    if latest_ck:
        probe_hdrs["Cookie"] = latest_ck

    v_items = []
    a_items = []
    need_cookie_out = False
    thumb = ""
    title_out = str(files[0].get("server_filename") or "TeraBox File")
    for fobj in files[:16]:
        fname = str(fobj.get("server_filename") or "TeraBox_File").strip()
        short_nm = fname[:34] + ("..." if len(fname) > 34 else "")
        fsize = int(fobj.get("size") or 0) if str(fobj.get("size") or "0").isdigit() else 0
        fext = _cloud_ext_from_name_v217(fname, "mp4")
        fkind = _cloud_kind_for_ext_v217(fext)
        f_thumb = ""
        if isinstance(fobj.get("thumbs"), dict):
            f_thumb = str(fobj["thumbs"].get("url3") or fobj["thumbs"].get("url2") or fobj["thumbs"].get("url1") or "").strip()
        if not thumb and f_thumb:
            thumb = f_thumb
        dlink = str(fobj.get("dlink") or "").strip()
        added_this = False
        if dlink.startswith("http"):
            ok_u, is_hls_p, p_sz, n_ck = _probe_cloud_media_v217(dlink, probe_hdrs, want_hls=False, timeout=5)
            cand_u = ok_u if (ok_u and not is_hls_p) else (dlink if fkind in ("audio", "photo", "file") else "")
            if cand_u:
                if n_ck or (cand_u == dlink and latest_ck):
                    need_cookie_out = True
                sz_lbl = fmt_size(fsize or p_sz)
                lbl = f"{short_nm} ({fext.upper()}){sz_lbl}" if len(files) > 1 else f"Download {fext.upper()}{sz_lbl}"
                entry = (fkind, lbl, f"__file__|{fext}|{cand_u}", False, None, fext, 0)
                if fkind == "audio":
                    a_items.append(entry)
                else:
                    v_items.append(entry)
                added_this = True
        if added_this:
            continue
        if fkind == "photo" and f_thumb.startswith("http"):
            lbl = f"{short_nm} ({fext.upper()})" if len(files) > 1 else f"Download Photo ({fext.upper()})"
            v_items.append(("photo", lbl, f"__file__|{fext}|{f_thumb}", False, None, fext, 0))
            continue
        fs_id = str(fobj.get("fs_id") or "")
        if fkind == "video" and shareid and uk and fs_id and sign and ts_val:
            for q_tag, q_lbl in (("M3U8_AUTO_720", "720p HD"), ("M3U8_AUTO_480", "480p"), ("M3U8_AUTO_360", "360p")):
                sp = {
                    "uk": uk, "shareid": shareid, "type": q_tag,
                    "fid": fs_id, "sign": sign, "timestamp": ts_val,
                    "app_id": "250528", "web": "1", "channel": "dubox", "clienttype": "0",
                    "isplayer": "1", "check_blue": "1",
                }
                if js_token:
                    sp["jsToken"] = js_token
                su = f"https://{host}/share/streaming?" + urlencode(sp)
                ok_s, is_hls_s, _, n_ck = _probe_cloud_media_v217(su, probe_hdrs, want_hls=True, timeout=5)
                if ok_s and is_hls_s:
                    if n_ck or latest_ck:
                        need_cookie_out = True
                    lbl = f"{short_nm} • {q_lbl}" if len(files) > 1 else f"Video {q_lbl} (Stream MP4)"
                    v_items.append(("v", lbl, f"__hls__|{ok_s}", False, None, "mp4", 0))
                    added_this = True
                    if len(files) > 1:
                        break
        if (not added_this) and dlink.startswith("http"):
            if latest_ck:
                need_cookie_out = True
            sz_lbl = fmt_size(fsize)
            lbl = f"{short_nm} ({fext.upper()}){sz_lbl}" if len(files) > 1 else f"Download {fext.upper()}{sz_lbl}"
            entry = (fkind, lbl, f"__file__|{fext}|{dlink}", False, None, fext, 0)
            if fkind == "audio":
                a_items.append(entry)
            else:
                v_items.append(entry)

    if not v_items and not a_items:
        return None
    if len(files) > 1:
        title_out = f"TeraBox ({len(v_items) + len(a_items)} files)"
    out_hdrs = {"User-Agent": ua, "Referer": final_url}
    if need_cookie_out and latest_ck:
        out_hdrs["Cookie"] = latest_ck
    return (title_out, thumb, v_items, a_items, out_hdrs)

def _extract_diskwala_public_v217(url, base_hdrs):
    import html as _html_m
    if url.startswith("http://"):
        url = "https://" + url[7:]
    if not _is_safe_public_https_v217(url):
        return None
    opener = urllib.request.build_opener(
        urllib.request.HTTPSHandler(context=build_strict_ssl_context()),
        _CloudSafeRedirectV217(),
    )
    saved_ck = str((base_hdrs or {}).get("Cookie") or "") or _get_saved_cloud_cookie_v217(url)
    ua = str((base_hdrs or {}).get("User-Agent") or _CLOUD_UA_V217)
    hdrs = {
        "User-Agent": ua,
        "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language": "en-US,en;q=0.9",
    }
    if saved_ck:
        hdrs["Cookie"] = saved_ck
    try:
        req = urllib.request.Request(url, headers=hdrs, method="GET")
        with opener.open(req, timeout=8) as resp:
            final_url = str(resp.geturl() or url)
            raw_html = resp.read(750000).decode("utf-8", "ignore")
    except Exception:
        return None
    if not raw_html or not _is_safe_public_https_v217(final_url):
        return None

    norm = raw_html.replace("\\/", "/").replace("\\u0026", "&").replace("\\u002F", "/")
    norm = _html_m.unescape(norm)
    title_out = "DiskWala Media"
    mt = re.search(r'property=["\']og:title["\'][^>]+content=["\']([^"\']{2,100})["\']', norm, re.I)
    if not mt:
        mt = re.search(r"<title[^>]*>([^<]{2,100})</title>", norm, re.I)
    if mt:
        cand_t = re.sub(r"\s+", " ", mt.group(1)).strip()
        if cand_t and "diskwala" not in cand_t.lower()[:12]:
            title_out = cand_t
    thumb = ""
    mth = re.search(r'property=["\']og:image["\'][^>]+content=["\'](https?://[^"\']+)["\']', norm, re.I)
    if mth:
        thumb = mth.group(1)

    cands = []
    seen_u = set()
    for pat in (
        r'property=["\']og:video(?::secure_url)?["\'][^>]+content=["\'](https?://[^"\']+)["\']',
        r'<(?:video|source)[^>]+src=["\'](https?://[^"\']+)["\']',
        r'["\'](?:videoUrl|video_url|downloadUrl|download_url|fileUrl|file_url|streamUrl|stream_url|hlsUrl|playUrl|src)["\']\s*:\s*["\'](https?://[^"\']+)["\']',
        r'(https?://[^\s"\'<>\\]+?\.(?:m3u8|mp4|mkv|webm|mov|pdf|zip|mp3|m4a)(?:\?[^\s"\'<>\\]*)?)',
    ):
        for m in re.finditer(pat, norm, re.I):
            cu = m.group(1).strip()
            cl = cu.lower()
            if cu in seen_u or any(b in cl for b in ("/ads/", "doubleclick", "googlesyndication", ".jpg", ".png", ".webp", ".svg", ".js", ".css", "favicon", "logo")):
                continue
            seen_u.add(cu)
            cands.append(cu)
            if len(cands) >= 12:
                break
        if len(cands) >= 12:
            break

    if not cands:
        return None
    same_bd = (_cloud_base_domain_v217(url) == _cloud_base_domain_v217(final_url))
    v_items = []
    a_items = []
    need_cookie_out = False
    for cu in cands[:6]:
        want_hls = (".m3u8" in cu.lower())
        p_hdrs = {"User-Agent": ua, "Referer": final_url}
        if same_bd and saved_ck and _cloud_base_domain_v217(cu) == _cloud_base_domain_v217(final_url):
            p_hdrs["Cookie"] = saved_ck
        ok_u, is_hls_p, sz, n_ck = _probe_cloud_media_v217(cu, p_hdrs, want_hls=want_hls, timeout=4)
        if not ok_u:
            continue
        if n_ck:
            need_cookie_out = True
        if is_hls_p:
            v_items.append(("v", "Video (Stream MP4)", f"__hls__|{ok_u}", False, None, "mp4", 0))
            break
        ext = _cloud_ext_from_name_v217(ok_u, "mp4")
        fkind = _cloud_kind_for_ext_v217(ext)
        lbl = f"Download {ext.upper()}{fmt_size(sz)}"
        entry = (fkind, lbl, f"__file__|{ext}|{ok_u}", False, None, ext, 0)
        if fkind == "audio":
            a_items.append(entry)
        else:
            v_items.append(entry)
        if len(v_items) + len(a_items) >= 4:
            break

    if not v_items and not a_items:
        return None
    out_hdrs = {"User-Agent": ua, "Referer": final_url}
    if need_cookie_out and same_bd and saved_ck:
        out_hdrs["Cookie"] = saved_ck
    return (title_out, thumb, v_items, a_items, out_hdrs)

def _extract_cloud_no_login_v217(url, custom_headers=None):
    kind = _cloud_share_kind(url)
    if not kind:
        return None
    low_path = str(url or "").lower().split("?", 1)[0]
    if any(low_path.endswith(_e) for _e in DIRECT_MEDIA_EXTS):
        return None
    if kind == "TeraBox":
        return _extract_terabox_public_v217(url, custom_headers)
    if kind == "DiskWala":
        return _extract_diskwala_public_v217(url, custom_headers)
    return None

_WEB_VIDEO_PAGE_HINTS_V218 = (
    "/videos/", "/video/", "/watch", "/embed/", "/clip/", "/reels/",
    "/v/", "/media/", "/movie/", "/episode/",
)

def _looks_like_video_page_v218(url):
    lu = str(url or "").lower()
    if any(lu.split("?", 1)[0].endswith(e) for e in (".jpg", ".jpeg", ".png", ".webp", ".gif", ".pdf")):
        return False
    return any(h in lu for h in _WEB_VIDEO_PAGE_HINTS_V218)

def _norm_web_height_v218(h):
    try:
        h = int(h or 0)
    except Exception:
        return 0
    if h >= 2000: return 2160
    if h >= 1350: return 1440
    if h >= 980: return 1080
    if h >= 650: return 720
    if h >= 430: return 480
    if h >= 320: return 360
    if h >= 200: return 240
    if h >= 120: return 144
    return 0

def _detect_height_in_url_v218(u):
    s = str(u or "")
    best = 0
    for m in re.finditer(r"(?:^|[^0-9])(2160|1440|1080|720|480|360|240|144)p?(?:[^0-9]|$)", s, re.I):
        v = int(m.group(1))
        if v > best:
            best = v
    for m in re.finditer(r"(?:^|[^0-9])(\d{3,4})x(\d{3,4})(?:[^0-9]|$)", s, re.I):
        w, h = int(m.group(1)), int(m.group(2))
        if 144 <= w <= 7680 and 144 <= h <= 4320:
            nh = _norm_web_height_v218(min(w, h))
            if nh > best:
                best = nh
    return best

def _parse_iso8601_dur_v218(s):
    m = re.match(r"^P(?:(\d+)D)?T?(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?$", str(s or "").strip(), re.I)
    if not m:
        return 0.0
    tot = int(m.group(1) or 0) * 86400 + int(m.group(2) or 0) * 3600 + int(m.group(3) or 0) * 60 + float(m.group(4) or 0.0)
    return tot if 1.0 <= tot <= 43200.0 else 0.0

def _extract_page_dur_v218(norm_html):
    for pat in (
        r'property=["\']video:duration["\'][^>]+content=["\'](\d+(?:\.\d+)?)["\']',
        r'content=["\'](\d+(?:\.\d+)?)["\'][^>]+property=["\']video:duration["\']',
    ):
        m = re.search(pat, norm_html, re.I)
        if m:
            v = float(m.group(1))
            if 1.0 <= v <= 43200.0:
                return v
    for pat in (
        r'itemprop=["\']duration["\'][^>]+content=["\'](P[0-9A-Z.]+)["\']',
        r'content=["\'](P[0-9A-Z.]+)["\'][^>]+itemprop=["\']duration["\']',
    ):
        m = re.search(pat, norm_html, re.I)
        if m:
            v = _parse_iso8601_dur_v218(m.group(1))
            if v > 0:
                return v
    for m_ld in re.finditer(r'<script[^>]*type=["\']application/ld\+json["\'][^>]*>(.*?)</script>', norm_html, re.I | re.S):
        blk = m_ld.group(1)
        if "videoobject" not in blk.lower():
            continue
        md = re.search(r'["\']duration["\']\s*:\s*["\'](P[0-9A-Z.]+)["\']', blk, re.I)
        if md:
            v = _parse_iso8601_dur_v218(md.group(1))
            if v > 0:
                return v
    m_vm = re.search(r'["\']videoModel["\']\s*:\s*\{.{0,1500}?["\']duration["\']\s*:\s*(\d+(?:\.\d+)?)', norm_html, re.I | re.S)
    if m_vm:
        v = float(m_vm.group(1))
        if 1.0 <= v <= 43200.0:
            return v
    return 0.0

def _sum_hls_extinf_v218(body_txt):
    tot = 0.0
    for m in re.finditer(r"#EXTINF:\s*(\d+(?:\.\d+)?)", str(body_txt or "")):
        try:
            tot += float(m.group(1))
        except Exception:
            pass
    return tot if 1.0 <= tot <= 43200.0 else 0.0

def _parse_hls_variants_v218(master_url, body_txt):
    from urllib.parse import urljoin
    out = []
    lines = [ln.strip() for ln in str(body_txt or "").splitlines() if ln.strip()]
    for i, ln in enumerate(lines):
        if ln.startswith("#EXT-X-STREAM-INF:"):
            h = 0
            mr = re.search(r"RESOLUTION=(\d+)x(\d+)", ln, re.I)
            if mr:
                w0, h0 = int(mr.group(1)), int(mr.group(2))
                h = _norm_web_height_v218(min(w0, h0)) if (w0 > 0 and h0 > 0) else _norm_web_height_v218(h0)
            if h <= 0:
                mn = re.search(r'NAME=["\']?(\d{3,4})p?', ln, re.I)
                if mn:
                    h = _norm_web_height_v218(int(mn.group(1)))
            avg_bw = 0
            ma = re.search(r"AVERAGE-BANDWIDTH=(\d+)", ln, re.I)
            if ma:
                avg_bw = int(ma.group(1))
            peak_bw = 0
            mb = re.search(r"(?<![A-Z-])BANDWIDTH=(\d+)", ln, re.I)
            if mb:
                peak_bw = int(mb.group(1))
            bw = avg_bw if avg_bw > 0 else peak_bw
            nxt_u = ""
            for j in range(i + 1, min(len(lines), i + 4)):
                if not lines[j].startswith("#"):
                    nxt_u = urljoin(master_url, lines[j])
                    break
            if nxt_u.startswith("https://"):
                if h <= 0:
                    h = _detect_height_in_url_v218(nxt_u)
                out.append((h, bw, nxt_u))
    by_h = {}
    for h, bw, u in out:
        key = h if h > 0 else bw
        prev = by_h.get(key)
        if prev is None or bw > prev[1]:
            by_h[key] = (h, bw, u)
    return sorted(by_h.values(), key=lambda x: (x[0], x[1]), reverse=True)

def _extract_web_video_html_v218(url, custom_headers=None):
    import html as _html_m
    from urllib.parse import urljoin
    u = str(url or "").strip()
    if u.startswith("http://"):
        u = "https://" + u[7:]
    if not _is_safe_public_https_v217(u):
        return None
    low_p = u.lower().split("?", 1)[0]
    if any(low_p.endswith(e) for e in (".jpg", ".jpeg", ".png", ".webp", ".gif", ".pdf", ".zip", ".mp3", ".m4a")):
        return None

    ua = str((custom_headers or {}).get("User-Agent") or _CLOUD_UA_V217)
    hdrs = {
        "User-Agent": ua,
        "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language": "en-US,en;q=0.9",
    }
    if isinstance(custom_headers, dict):
        for hk in ("Cookie", "Referer"):
            if custom_headers.get(hk):
                hdrs[hk] = str(custom_headers[hk])
    opener = urllib.request.build_opener(
        urllib.request.HTTPSHandler(context=build_strict_ssl_context()),
        _CloudSafeRedirectV217(),
    )
    try:
        req = urllib.request.Request(u, headers=hdrs, method="GET")
        with opener.open(req, timeout=9) as resp:
            final_url = str(resp.geturl() or u)
            ct = str(resp.headers.get("Content-Type") or "").lower()
            if not ("html" in ct or "text/" in ct or ct == ""):
                return None
            raw_html = resp.read(1800000).decode("utf-8", "ignore")
    except Exception:
        return None
    if not raw_html or not _is_safe_public_https_v217(final_url):
        return None

    norm = raw_html.replace("\\/", "/").replace("\\u0026", "&").replace("\\u002F", "/").replace("\\u002f", "/")
    norm = _html_m.unescape(norm)

    title_out = "Web Video"
    mt = re.search(r'property=["\']og:title["\'][^>]+content=["\']([^"\']{2,120})["\']', norm, re.I)
    if not mt:
        mt = re.search(r"<title[^>]*>([^<]{2,120})</title>", norm, re.I)
    if mt:
        title_out = re.sub(r"\s+", " ", mt.group(1)).strip()
    thumb = ""
    mth = re.search(r'property=["\']og:image["\'][^>]+content=["\'](https?://[^"\']+)["\']', norm, re.I)
    if mth:
        thumb = mth.group(1)
    dur_sec = _extract_page_dur_v218(norm)

    ad_bad = (
        "doubleclick", "googlesyndication", "exoclick", "trafficjunky", "juicyads",
        "tsyndicate", "popads", "adsterra", "/ads/", "/promo/", "banner",
        "preview", "trailer", "sprite", "flipbook", "hover", "teaser", "thumb",
        ".jpg", ".jpeg", ".png", ".webp", ".gif", ".svg", ".vtt", ".srt",
    )
    hls_cands = []
    mp4_cands = []
    seen = {}

    def _add_cand(raw_u, h_hint=0):
        cu = str(raw_u or "").strip().strip("\"'\\")
        if cu.startswith("//"):
            cu = "https:" + cu
        elif cu.startswith("/"):
            cu = urljoin(final_url, cu)
        if cu.startswith("http://"):
            cu = "https://" + cu[7:]
        if not cu.startswith("https://"):
            return
        cl = cu.lower()
        if any(b in cl for b in ad_bad):
            return
        hh = _norm_web_height_v218(h_hint) or _detect_height_in_url_v218(cu)
        prev_h = seen.get(cu)
        if prev_h is not None:
            if hh > prev_h:
                seen[cu] = hh
            return
        if len(seen) >= 160:
            return
        seen[cu] = hh
        if ".m3u8" in cl or "format=m3u8" in cl:
            hls_cands.append(cu)
        elif ".mp4" in cl or ".webm" in cl:
            mp4_cands.append(cu)

    for qpat in (
        r'["\'](2160|1440|1080|720|480|360|240)p?["\']\s*:\s*["\'](https?://[^"\'<>\\]+)["\']',
        r'["\'](?:quality|label)["\']\s*:\s*["\'](2160|1440|1080|720|480|360|240)p?["\'][^{}\[\]]{0,160}["\'](?:url|src|file)["\']\s*:\s*["\'](https?://[^"\'<>\\]+)["\']',
        r'["\'](?:url|src|file)["\']\s*:\s*["\'](https?://[^"\'<>\\]+)["\'][^{}\[\]]{0,160}["\'](?:quality|label)["\']\s*:\s*["\'](2160|1440|1080|720|480|360|240)p?["\']',
    ):
        for m in re.finditer(qpat, norm, re.I):
            g1, g2 = m.group(1), m.group(2)
            if g1.isdigit():
                _add_cand(g2, int(g1))
            elif g2.isdigit():
                _add_cand(g1, int(g2))

    for pat in (
        r'property=["\']og:video(?::secure_url)?["\'][^>]+content=["\']([^"\']+)["\']',
        r'["\'](?:contentUrl|hlsUrl|mp4File|videoUrl|video_url|streamUrl|fallback|url|src)["\']\s*:\s*["\']([^"\'<>\\]+?\.(?:m3u8|mp4|webm)(?=[?&#"\'\s<>\\]|$)(?:\?[^"\'<>\\]*)?)["\']',
        r'<(?:video|source)[^>]+src=["\']([^"\']+)["\']',
        r'(https?://[^\s"\'<>\\]+?\.(?:m3u8|mp4|webm)(?=[?&#"\'\s<>\\]|$)(?:\?[^\s"\'<>\\]*)?)',
    ):
        for m in re.finditer(pat, norm, re.I):
            _add_cand(m.group(1))

    def _hls_rank(x):
        xl = x.lower()
        is_multi = ("multi=" in xl)
        is_master = ("master" in xl or "_tpl_" in xl)
        is_av1 = ("av1" in xl or "av01" in xl)
        tier = 0 if is_multi else (1 if is_master else 2)
        h_est = seen.get(x, 0)
        return (tier, 1 if is_av1 else 0, -h_est, -len(x) if (is_multi or is_master) else len(x))

    hls_cands.sort(key=_hls_rank)
    dl_hdrs = {"User-Agent": ua, "Referer": final_url}

    by_h = {}
    found_master_multi = False
    extinf_probed = False

    for hu in hls_cands[:8]:
        if not _is_safe_public_https_v217(hu):
            continue
        try:
            r_h = urllib.request.Request(hu, headers=dl_hdrs, method="GET")
            with opener.open(r_h, timeout=6) as rr:
                fu = str(rr.geturl() or hu)
                body = rr.read(163840).decode("utf-8", "ignore")
            if "#EXTM3U" not in body:
                continue
            if "#EXT-X-STREAM-INF" in body:
                variants = _parse_hls_variants_v218(fu, body)
                if len(variants) >= 2:
                    found_master_multi = True
                if dur_sec <= 0 and variants and not extinf_probed:
                    extinf_probed = True
                    try:
                        _vu0 = variants[-1][2]
                        if _is_safe_public_https_v217(_vu0):
                            with opener.open(urllib.request.Request(_vu0, headers=dl_hdrs, method="GET"), timeout=4) as _rv:
                                dur_sec = _sum_hls_extinf_v218(_rv.read(262144).decode("utf-8", "ignore"))
                    except Exception:
                        pass
                for h, bw, vu in variants:
                    hk = _norm_web_height_v218(h)
                    est_sz = int(bw * dur_sec / 8.0) if (bw > 0 and dur_sec > 0) else 0
                    lbl = f"Video {res_label(hk)} (MP4){fmt_size(est_sz)}" if hk > 0 else f"Video HD (Stream MP4){fmt_size(est_sz)}"
                    item = ("v", lbl, f"__hls__|{vu}", False, None, "mp4", 0)
                    prev = by_h.get(hk)
                    if prev is None or (1, bw) > (prev[0], prev[1]):
                        by_h[hk] = (1, bw, item)
                if not variants and 0 not in by_h:
                    by_h[0] = (0, 0, ("v", "Video Best Quality (MP4)", f"__hls__|{fu}", False, None, "mp4", 0))
            else:
                if dur_sec <= 0:
                    dur_sec = _sum_hls_extinf_v218(body)
                hk = seen.get(hu, 0) or _detect_height_in_url_v218(fu)
                lbl = f"Video {res_label(hk)} (MP4)" if hk > 0 else "Video HD (MP4)"
                item = ("v", lbl, f"__hls__|{fu}", False, None, "mp4", 0)
                if hk not in by_h:
                    by_h[hk] = (1, 0, item)
            known_hs = [k for k in by_h.keys() if k > 0]
            if found_master_multi and len(known_hs) >= 3 and max(known_hs) >= 720:
                break
        except Exception:
            continue

    max_hls_h = max([k for k in by_h.keys() if k > 0], default=0)
    def _mp4_rank(x):
        xl = x.lower()
        is_av1 = ("av1" in xl or "av01" in xl)
        return (1 if is_av1 else 0, -seen.get(x, 0), len(x))
    mp4_cands.sort(key=_mp4_rank)

    probed_mp4 = 0
    for mu in mp4_cands:
        if probed_mp4 >= 8:
            break
        mh_est = seen.get(mu, 0)
        if by_h and max_hls_h >= 720 and mh_est > 0 and mh_est <= max_hls_h and mh_est in by_h:
            continue
        if by_h and max_hls_h >= 1080 and mh_est <= 0:
            continue
        probed_mp4 += 1
        ok_u, is_hls_p, sz, _ = _probe_cloud_media_v217(mu, dl_hdrs, want_hls=False, timeout=4)
        if not ok_u or is_hls_p:
            continue
        hk = mh_est or _detect_height_in_url_v218(ok_u)
        lbl = f"Video {res_label(hk)} MP4{fmt_size(sz)}" if hk > 0 else f"Video Direct MP4{fmt_size(sz)}"
        item = ("video", lbl, f"__file__|mp4|{ok_u}", False, None, "mp4", 0)
        prev = by_h.get(hk)
        if prev is None or (2, sz) > (prev[0], prev[1]):
            by_h[hk] = (2, sz, item)

    if not by_h:
        return None
    if len(by_h) > 1 and 0 in by_h:
        by_h.pop(0, None)
    v_items = [by_h[k][2] for k in sorted(by_h.keys(), reverse=True)][:8]
    return (title_out, thumb, v_items, [], dl_hdrs)

def _cloud_share_kind(url):
    try:
        from urllib.parse import urlparse
        h = (urlparse(str(url or "").strip()).hostname or "").lower()
    except Exception:
        h = ""
    if not h:
        return ""
    for d in (
        "terabox.com", "teraboxapp.com", "1024terabox.com", "1024tera.com",
        "terasharelink.com", "teraboxlink.com", "teraboxurl.com",
        "nephobox.com", "freeterabox.com", "mirrobox.com", "4funbox.com",
        "momerybox.com", "tibibox.com", "terafileshare.com", "dubox.com",
        "terabox.app", "1024terabox.app", "terabox.club", "terabox.fun", "teraboxshare.com", "terasharefile.com",
        "terashareus.com", "terabox.to", "terabox.me", "terabox.cc", "terabox.xyz",
        "terabox.online", "terabox.live", "terabox.site", "terabox.pro", "terabox.vip",
        "terabox.co", "terabox.net", "terabox.org", "1024terabox.net", "1024tera.app",
        "1024tera.co", "teraboxapp.net", "teraboxlink.net", "terasharelink.net",
        "teraboxurl.net", "teraboxshare.net", "teraboxfile.com", "teraboxfast.com",
        "terashare.com", "terabox1024.com", "teraboxdl.com", "teralink.me",
    ):
        if h == d or h.endswith("." + d):
            return "TeraBox"
    if any(tok in h for tok in ("terabox", "1024tera", "terashare", "terafileshare", "nephobox", "mirrobox", "4funbox", "momerybox", "tibibox", "dubox")):
        return "TeraBox"
    for d in ("diskwala.com", "diskwala.app", "dwala.app"):
        if h == d or h.endswith("." + d):
            return "DiskWala"
    return ""


def _strip_media_ext_v32(name):
    _s = re.sub(r'(?i)(?:\.(?:mp4|mkv|webm|mov|avi|m4v|3gp|mp3|m4a|opus|aac|wav|flac|ogg|jpg|jpeg|png|webp|pdf))+$', '', str(name or '')).strip(' ._')
    return _s or 'MyTube_Media'


def open_sniffer_browser(start_url=None, keep_session=False):
    if not ANDROID_READY: return False
    try:
        mActivity = PythonActivity.mActivity
        if not mActivity: return False
        _su = str(start_url or "").strip()
        if _su.lower().startswith("http://"):
            _su = "https://" + _su[7:]
        elif _su.lower().startswith("https://"):
            _su = "https://" + _su[8:]
        _launched = False
        if BrowserSnifferCls is not None and hasattr(BrowserSnifferCls, "launchWithUrl"):
            try:
                BrowserSnifferCls.launchWithUrl(mActivity, _su, bool(keep_session))
                _launched = True
            except Exception:
                _launched = False
        if not _launched:
            intent = Intent()
            intent.setClassName(mActivity.getPackageName(), "com.clipflowapps.clipflowsaver.BrowserSnifferActivity")
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if _su:
                try: intent.setData(Uri.parse(_su))
                except Exception: pass
                try:
                    JStr = autoclass("java.lang.String")
                    intent.putExtra(JStr("start_url"), JStr(_su))
                except Exception:
                    intent.putExtra("start_url", _su)
            if keep_session:
                intent.putExtra("keep_session", True)
            mActivity.startActivity(intent)
        return True
    except Exception as e:
        show_toast(f"Browser error: {str(e)[:50]}")
        return False



def get_webview_cookie_header(url):
    ck = ""
    try:
        if BrowserSnifferCls is not None:
            for mname in ("getCookiesForUrl", "getCookieForUrl", "getCookieHeader"):
                if hasattr(BrowserSnifferCls, mname):
                    val = getattr(BrowserSnifferCls, mname)(str(url or ""))
                    if val:
                        ck = str(val).strip()
                        break
    except Exception:
        pass
    if not ck:
        try:
            CM = autoclass("android.webkit.CookieManager")
            val = CM.getInstance().getCookie(str(url or ""))
            if val:
                ck = str(val).strip()
        except Exception:
            pass

    low = str(url or "").lower()
    if "instagram.com" in low or "instagr.am" in low:
        try:
            act = PythonActivity.mActivity if "PythonActivity" in globals() else None
            fdir = act.getFilesDir().getAbsolutePath() if act is not None else ""
            ck_file = os.path.join(fdir, "ig_session.ck") if fdir else ""
            if ck and "sessionid=" in ck:
                if act is not None:
                    try:
                        autoclass("com.clipflowapps.clipflowsaver.SecureStorageHelper").writeSecretFile(act, "ig_session.ck", ck)
                    except Exception:
                        pass
                return ck
            if BrowserSnifferCls is not None and act is not None and hasattr(BrowserSnifferCls, "getSavedInstagramCookie"):
                saved = str(BrowserSnifferCls.getSavedInstagramCookie(act) or "").strip()
                if saved and "sessionid=" in saved:
                    return saved
            if act is not None:
                try:
                    saved = str(autoclass("com.clipflowapps.clipflowsaver.SecureStorageHelper").readSecretFile(act, "ig_session.ck") or "").strip()
                    if saved and "sessionid=" in saved:
                        return saved
                except Exception:
                    pass
        except Exception:
            pass
    return ck

def get_ffmpeg_bin():
    if ANDROID_READY:
        try:
            ctx = get_app_context()
            if ctx:
                lib_dir = str(ctx.getApplicationInfo().nativeLibraryDir)
                cand = os.path.join(lib_dir, "libffmpegbin.so")
                if os.path.exists(cand): return cand, lib_dir
        except Exception: pass
    return None, None

def write_instagram_cookiefile():
    try:
        ck = get_webview_cookie_header("https://www.instagram.com/")
        if not ck or "sessionid=" not in ck:
            return None
        import tempfile
        cpath = os.path.join(tempfile.gettempdir(), "mytube_ig_cookies.txt")
        lines = ["# Netscape HTTP Cookie File\n"]
        exp = str(int(time.time()) + 86400 * 30)
        for part in ck.split(";"):
            part = part.strip()
            if "=" not in part:
                continue
            k, v = part.split("=", 1)
            k, v = k.strip(), v.strip()
            if k:
                lines.append(f".instagram.com\tTRUE\t/\tTRUE\t{exp}\t{k}\t{v}\n")
        with open(cpath, "w", encoding="utf-8") as f:
            f.writelines(lines)
        try: os.chmod(cpath, 0o600)
        except Exception: pass
        return cpath
    except Exception:
        return None

def wipe_instagram_cookiefile(cpath=None):
    try:
        import tempfile
        p = cpath or os.path.join(tempfile.gettempdir(), "mytube_ig_cookies.txt")
        if p and os.path.isfile(p):
            try:
                sz = min(os.path.getsize(p), 65536)
                with open(p, "wb") as _wf:
                    if sz > 0: _wf.write(b"\x00" * sz)
            except Exception: pass
            os.remove(p)
    except Exception:
        pass


_MT_CB_STATE = {}
_MT_CB_LOCK = threading.Lock()

def _mt_cb_allow(url_str):
    try:
        from urllib.parse import urlsplit as _cb_us
        host = (_cb_us(str(url_str or "")).hostname or "").lower()
        if not host:
            return True
        now = time.time()
        with _MT_CB_LOCK:
            st = _MT_CB_STATE.get(host)
            if st and now < st[1]:
                return False
    except Exception:
        pass
    return True

def _mt_cb_record(url_str, ok):
    try:
        from urllib.parse import urlsplit as _cb_us
        host = (_cb_us(str(url_str or "")).hostname or "").lower()
        if not host:
            return
        now = time.time()
        with _MT_CB_LOCK:
            if ok:
                _MT_CB_STATE.pop(host, None)
            else:
                cnt, _until = _MT_CB_STATE.get(host, (0, 0.0))
                cnt += 1
                _MT_CB_STATE[host] = (0, now + 45.0) if cnt >= 3 else (cnt, 0.0)
    except Exception:
        pass

def _mt_ca_bundle_path():
    try:
        import certifi as _cf_mt
        p = _cf_mt.where()
        if p and os.path.isfile(p):
            return p
    except Exception:
        pass
    return True

def _mt_verified_ssl_ctx():
    import ssl as _ssl_v
    ca = _mt_ca_bundle_path()
    try:
        if isinstance(ca, str) and os.path.isfile(ca):
            return _ssl_v.create_default_context(cafile=ca)
    except Exception:
        pass
    return _ssl_v.create_default_context()

def resolve_instagram_share_url(url):
    u = str(url or "").strip()
    if "/share/" not in u.lower():
        return u
    try:
        import ssl, urllib.request
        ssl_ctx = _mt_verified_ssl_ctx()
        req = urllib.request.Request(
            u,
            headers={
                "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
                "Accept-Language": "en-US,en;q=0.9",
            },
        )
        with urllib.request.urlopen(req, timeout=10, context=ssl_ctx) as resp:
            fu = resp.geturl() or u
            if "instagram.com" in fu.lower() and "accounts/login" not in fu.lower():
                return fu
    except Exception:
        pass
    return u


def urlopen_media_safe(url_or_req, *args, **kwargs):
    import ssl as _ssl_m, urllib.request as _ur_m
    if "context" not in kwargs:
        kwargs["context"] = _mt_verified_ssl_ctx()
    if isinstance(url_or_req, str):
        u_str = url_or_req
        req = _ur_m.Request(u_str)
    else:
        req = url_or_req
        u_str = getattr(req, "full_url", "") or ""
    low = u_str.lower()
    hdrs = {k.lower(): v for k, v in req.header_items()} if hasattr(req, "header_items") else {}
    if "user-agent" not in hdrs:
        req.add_header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
    if "accept" not in hdrs:
        req.add_header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
    if any(d in low for d in ("instagram.com", "cdninstagram.com", "fbcdn.net")):
        if "referer" not in hdrs:
            req.add_header("Referer", "https://www.instagram.com/")
        if "cookie" not in hdrs:
            try:
                _ck = get_webview_cookie_header("https://www.instagram.com/")
                if _ck:
                    req.add_header("Cookie", _ck)
            except Exception:
                pass
    if any(d in low for d in ("rapidcdn", "snapsave")) and "referer" not in hdrs:
        req.add_header("Referer", "https://snapsave.app/")
    if not args and "timeout" not in kwargs:
        kwargs["timeout"] = 12
    return _ur_m.urlopen(req, *args, **kwargs)


# [MYTUBE_HOOK:PY_PHOTO_DEDUP_V171]
def _dedup_photo_key_v171(url):
    import re as _re171
    from urllib.parse import urlsplit as _us171, parse_qs as _pq171
    u = str(url or "").strip().replace("\\u0026", "&").replace("\\/", "/").replace("&amp;", "&")
    if not u:
        return ""
    try:
        sp = _us171(u)
        path = sp.path or ""
        base = path.rstrip("/").rsplit("/", 1)[-1].lower()
        stem = _re171.sub(r'\.(jpe?g|png|webp|gif|bmp|heic|heif)$', '', base)
        stem = _re171.sub(r'[_-](?:[sp]\d{2,4}x\d{2,4}|[a-z]\d{2,4})$', '', stem)
        if _re171.search(r'\d{6,}', stem):
            return ("id", stem)
        qs = _pq171(sp.query or "")
        igk = qs.get("ig_cache_key", [])
        if igk and igk[0]:
            return ("igk", str(igk[0]).split(".", 1)[0])
        if len(stem) >= 8 and stem not in ("image", "photo", "media", "picture", "download", "default", "thumbnail"):
            return ("file", stem)
        return ("path", sp.netloc.lower(), path)
    except Exception:
        return u.split("?", 1)[0]

def _photo_res_score_v171(url):
    import re as _re171
    u = str(url or "").lower()
    score = 0
    if "stp=" not in u and not _re171.search(r'/[sp]\d{2,4}x\d{2,4}/', u):
        score += 20000000
    dims = _re171.findall(r'(\d{3,4})x(\d{3,4})', u)
    if dims:
        score += max(int(w) * int(h) for w, h in dims)
    if ".jpg" in u or ".jpeg" in u or ".png" in u:
        score += 500
    return score

def _dedup_photo_entries_v171(items, url_fn):
    if not items:
        return items
    out = []
    pos = {}
    scores = {}
    for item in items:
        try:
            u = str(url_fn(item) or "")
        except Exception:
            u = ""
        k = _dedup_photo_key_v171(u)
        if not k:
            out.append(item)
            continue
        sc = _photo_res_score_v171(u)
        if k in pos:
            if sc > scores[k]:
                out[pos[k]] = item
                scores[k] = sc
        else:
            pos[k] = len(out)
            scores[k] = sc
            out.append(item)
    return out

# [MYTUBE_HOOK:IG_FALLBACK_V174]
def _extract_instagram_fallback_v174(url):
    import json as _j174, re as _r174, ssl as _ssl174
    import urllib.request as _ur174, urllib.parse as _up174
    u = str(url or "").strip()
    if not u:
        return []
    try:
        if "resolve_instagram_share_url" in globals():
            u = resolve_instagram_share_url(u) or u
    except Exception:
        pass

    m_sc = _r174.search(r'/(?:p|reel|reels|tv)/([A-Za-z0-9_-]{5,30})', u)
    sc = m_sc.group(1) if m_sc else ""

    ctx = _mt_verified_ssl_ctx()
    ua_web = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    ua_mob = "Instagram 317.0.0.34.109 Android (33/13; 420dpi; 1080x2400; Xiaomi; Redmi Note 14 Pro; qcom; en_IN; 564223123)"

    ck_hdr = ""
    csrf = ""
    try:
        if "get_webview_cookie_header" in globals():
            ck_hdr = get_webview_cookie_header("https://www.instagram.com/") or ""
            mc = _r174.search(r'(?:^|;\s*)csrftoken=([^;]+)', ck_hdr)
            if mc:
                csrf = mc.group(1).strip()
    except Exception:
        pass

    def _clean(raw_u):
        if not raw_u:
            return ""
        s = str(raw_u).strip()
        s = s.replace("\\u0026", "&").replace("\\/", "/").replace("&amp;", "&").rstrip("\\")
        return s if s.startswith("http") else ""

    def _bad_img(raw_u):
        lo = str(raw_u or "").lower()
        if not lo.startswith("http"):
            return True
        bad = (
            "t51.2885-19", "s150x150", "s320x320", "p150x150",
            "profile_pic", "avatar", "static.cdninstagram.com",
            "/rsrc.php/", "sprite", "emoji", "blank.gif", "favicon"
        )
        return any(b in lo for b in bad)

    def _ext_of(raw_u, default="jpg"):
        p = str(raw_u or "").split("?", 1)[0].lower()
        for e in ("mp4", "mkv", "webm", "mov", "m4a", "mp3", "aac", "png", "webp", "jpg", "jpeg"):
            if p.endswith("." + e):
                return "jpg" if e == "jpeg" else e
        return default

    def _http_fetch(target_u, headers, data=None, timeout=6):
        if not _mt_cb_allow(target_u):
            return ""
        try:
            req = _ur174.Request(target_u, data=data, headers=headers)
            with _ur174.urlopen(req, timeout=timeout, context=ctx) as resp:
                txt = resp.read(2500000).decode("utf-8", errors="ignore")
                _mt_cb_record(target_u, True)
                return txt
        except Exception:
            pass
        try:
            import requests as _rq174
            _ca = _mt_ca_bundle_path()
            if data is not None:
                r = _rq174.post(target_u, data=data, headers=headers, timeout=timeout, verify=_ca)
            else:
                r = _rq174.get(target_u, headers=headers, timeout=timeout, verify=_ca)
            if r.status_code == 200 and r.text:
                _mt_cb_record(target_u, True)
                return r.text[:2500000]
            if r.status_code >= 500:
                _mt_cb_record(target_u, False)
        except Exception:
            _mt_cb_record(target_u, False)
        return ""

    found_vid = []
    found_img = []
    found_aud = []
    seen_vid = set()

    def _add_v(vu):
        vu = _clean(vu)
        if not vu:
            return
        k = vu.split("?", 1)[0]
        if k not in seen_vid:
            seen_vid.add(k)
            found_vid.append(vu)

    def _add_i(iu):
        iu = _clean(iu)
        if iu and not _bad_img(iu):
            found_img.append(iu)

    def _add_a(au):
        au = _clean(au)
        if au and au not in found_aud:
            found_aud.append(au)

    def _pick_best_res(node):
        if not isinstance(node, dict):
            return ""
        cands = []
        iv2 = node.get("image_versions2")
        if isinstance(iv2, dict) and isinstance(iv2.get("candidates"), list):
            for c in iv2["candidates"]:
                if isinstance(c, dict) and c.get("url"):
                    cands.append((int(c.get("width") or 0) * int(c.get("height") or 0), c["url"]))
        drs = node.get("display_resources")
        if isinstance(drs, list):
            for r in drs:
                if isinstance(r, dict) and r.get("src"):
                    cands.append((int(r.get("config_width") or 0) * int(r.get("config_height") or 0), r["src"]))
        if cands:
            cands.sort(key=lambda x: x[0], reverse=True)
            return cands[0][1]
        return node.get("display_url") or ""

    def _pick_best_vid(node):
        if not isinstance(node, dict):
            return ""
        if node.get("video_url"):
            return node["video_url"]
        vv = node.get("video_versions")
        if isinstance(vv, list) and vv:
            best = max(
                (v for v in vv if isinstance(v, dict) and v.get("url")),
                key=lambda v: int(v.get("width") or 0) * int(v.get("height") or 0),
                default=None,
            )
            if best:
                return best["url"]
        return ""

    def _parse_media_node(node):
        if not isinstance(node, dict):
            return
        sc_edges = (node.get("edge_sidecar_to_children") or {}).get("edges")
        if isinstance(sc_edges, list) and sc_edges:
            for ed in sc_edges:
                nd = ed.get("node") if isinstance(ed, dict) else None
                if not isinstance(nd, dict):
                    continue
                vu = _pick_best_vid(nd)
                if nd.get("is_video") and vu:
                    _add_v(vu)
                else:
                    _add_i(_pick_best_res(nd))
            return
        cm = node.get("carousel_media")
        if isinstance(cm, list) and cm:
            for it in cm:
                if not isinstance(it, dict):
                    continue
                vu = _pick_best_vid(it)
                if vu and (it.get("media_type") == 2 or it.get("video_versions")):
                    _add_v(vu)
                else:
                    _add_i(_pick_best_res(it))
            return
        vu = _pick_best_vid(node)
        if vu and (node.get("is_video") or node.get("media_type") == 2 or node.get("video_url")):
            _add_v(vu)
        else:
            _add_i(_pick_best_res(node))

    def _build_out():
        imgs = _dedup_photo_entries_v171(found_img, lambda x: x)
        out = []
        for idx, vu in enumerate(found_vid, 1):
            lbl = f"Video {idx}" if len(found_vid) > 1 else "Instagram Video"
            out.append((lbl, _ext_of(vu, "mp4"), vu))
        for idx, iu in enumerate(imgs, 1):
            lbl = f"Photo {idx}" if len(imgs) > 1 else "Instagram Photo"
            out.append((lbl, _ext_of(iu, "jpg"), iu))
        for idx, au in enumerate(found_aud, 1):
            lbl = f"Audio {idx}" if len(found_aud) > 1 else "Instagram Audio"
            out.append((lbl, _ext_of(au, "m4a"), au))
        return out

    # Cookie modes: anonymous FIRST (fixes stale Android WebView cookies), then with cookies if needed
    cookie_modes = [False, True] if ck_hdr else [False]

    # Method 1: Instagram Web GraphQL POST
    if sc:
        for use_ck in cookie_modes:
            for doc_id in ("8845758582119845", "10015901848480474", "24368985919464652"):
                try:
                    body = _up174.urlencode({
                        "variables": _j174.dumps({"shortcode": sc}, separators=(",", ":")),
                        "doc_id": doc_id,
                    }).encode("utf-8")
                    hdrs = {
                        "User-Agent": ua_web,
                        "Accept": "*/*",
                        "Content-Type": "application/x-www-form-urlencoded",
                        "X-IG-App-ID": "936619743392459",
                        "X-ASBD-ID": "129477",
                        "X-Requested-With": "XMLHttpRequest",
                        "Origin": "https://www.instagram.com",
                        "Referer": f"https://www.instagram.com/p/{sc}/",
                    }
                    if use_ck and ck_hdr:
                        hdrs["Cookie"] = ck_hdr
                        if csrf:
                            hdrs["X-CSRFToken"] = csrf
                    raw = _http_fetch("https://www.instagram.com/graphql/query/", hdrs, data=body, timeout=5)
                    if not raw or not raw.lstrip().startswith("{"):
                        continue
                    data = _j174.loads(raw)
                    d = data.get("data") if isinstance(data, dict) else None
                    node = (d.get("xdt_shortcode_media") or d.get("shortcode_media")) if isinstance(d, dict) else None
                    if isinstance(node, dict):
                        _parse_media_node(node)
                        res = _build_out()
                        if res:
                            return res
                except Exception:
                    continue

    # Method 2: Instagram /embed/captioned/ and /embed/ (anonymous first, handles escaped carousel JSON)
    if sc:
        for use_ck in cookie_modes:
            for ep in (
                f"https://www.instagram.com/p/{sc}/embed/captioned/",
                f"https://www.instagram.com/p/{sc}/embed/",
            ):
                try:
                    hdrs = {
                        "User-Agent": ua_web,
                        "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                        "Accept-Language": "en-US,en;q=0.9",
                        "Referer": "https://www.instagram.com/",
                    }
                    if use_ck and ck_hdr:
                        hdrs["Cookie"] = ck_hdr
                    html = _http_fetch(ep, hdrs, timeout=5)
                    if not html:
                        continue
                    unesc = html.replace('\\"', '"').replace('\\\\/', '/').replace('\\/', '/').replace('\\u0026', '&')
                    for m in _r174.finditer(r'"video_url"\s*:\s*"(https?:[^"]+)"', unesc):
                        _add_v(m.group(1))
                    for m in _r174.finditer(r'"display_url"\s*:\s*"(https?:[^"]+)"', unesc):
                        _add_i(m.group(1))
                    if not found_vid and not found_img:
                        for m in _r174.finditer(r'class="[^"]*EmbeddedMediaImage[^"]*"[^>]*src="([^"]+)"', html):
                            _add_i(m.group(1))
                        for m in _r174.finditer(r'src="([^"]+)"[^>]*class="[^"]*EmbeddedMediaImage[^"]*"', html):
                            _add_i(m.group(1))
                    res = _build_out()
                    if res:
                        return res
                except Exception:
                    continue

    # Method 3: Instagram Mobile Media Info API
    if sc:
        try:
            _alpha = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
            _mid = 0
            for _ch in sc[:11]:
                _ix = _alpha.find(_ch)
                if _ix < 0:
                    _mid = 0
                    break
                _mid = (_mid << 6) + _ix
            if _mid > 0:
                for use_ck in cookie_modes:
                    hdrs = {
                        "User-Agent": ua_mob,
                        "X-IG-App-ID": "936619743392459",
                        "Accept": "*/*",
                    }
                    if use_ck and ck_hdr:
                        hdrs["Cookie"] = ck_hdr
                    raw = _http_fetch(f"https://i.instagram.com/api/v1/media/{_mid}/info/", hdrs, timeout=5)
                    if not raw or not raw.lstrip().startswith("{"):
                        continue
                    j = _j174.loads(raw)
                    items = j.get("items") if isinstance(j, dict) else None
                    if isinstance(items, list) and items:
                        _parse_media_node(items[0])
                        res = _build_out()
                        if res:
                            return res
        except Exception:
            pass

    # Method 4: yt-dlp direct fallback (anonymous first, then with cookiefile)
    try:
        import yt_dlp as _ytd174
        for use_ck in cookie_modes:
            _opts = {
                "quiet": True,
                "no_warnings": True,
                "skip_download": True,
                "socket_timeout": 7,
                "extractor_retries": 0,
                "http_headers": {
                    "User-Agent": ua_web,
                    "X-IG-App-ID": "936619743392459",
                },
            }
            _cf = None
            if use_ck:
                if ck_hdr:
                    _opts["http_headers"]["Cookie"] = ck_hdr
                if "write_instagram_cookiefile" in globals():
                    try:
                        _cf = write_instagram_cookiefile()
                        if _cf:
                            _opts["cookiefile"] = _cf
                    except Exception:
                        pass
            try:
                with _ytd174.YoutubeDL(_opts) as ydl:
                    info = ydl.extract_info(u, download=False)
            except Exception:
                continue
            finally:
                if _cf: wipe_instagram_cookiefile(_cf)
            if isinstance(info, dict):
                entries = info.get("entries") or [info]
                for ent in entries:
                    if not isinstance(ent, dict):
                        continue
                    v_url = ""
                    fmts = ent.get("formats") or []
                    def _ig_has_audio_rank(f_obj):
                        ac = str(f_obj.get("acodec") or "").lower()
                        if ac and ac != "none":
                            return 2
                        if not ac:
                            return 1
                        return 0
                    mp4s = [
                        f for f in fmts
                        if isinstance(f, dict) and f.get("url")
                        and str(f.get("vcodec") or "").lower() != "none"
                        and str(f.get("ext") or "").lower() in ("mp4", "webm", "mov")
                    ]
                    if mp4s:
                        mp4s.sort(key=lambda f: (_ig_has_audio_rank(f), int(f.get("height") or 0), float(f.get("tbr") or 0)), reverse=True)
                        v_url = mp4s[0]["url"]
                    elif ent.get("url") and str(ent.get("ext") or "").lower() in ("mp4", "webm", "mov"):
                        v_url = ent["url"]
                    auds = [
                        f for f in fmts
                        if isinstance(f, dict) and f.get("url")
                        and str(f.get("vcodec") or "").lower() == "none"
                        and str(f.get("acodec") or "").lower() not in ("", "none")
                    ]
                    if auds:
                        auds.sort(key=lambda f: (1 if str(f.get("ext") or "").lower() in ("m4a", "mp3", "aac") else 0, float(f.get("abr") or f.get("tbr") or 0)), reverse=True)
                        _add_a(auds[0]["url"])
                    if v_url:
                        _add_v(v_url)
                    else:
                        t_url = ""
                        thumbs = ent.get("thumbnails") or []
                        if thumbs:
                            thumbs = [t for t in thumbs if isinstance(t, dict) and t.get("url")]
                            thumbs.sort(key=lambda t: int(t.get("width") or 0) * int(t.get("height") or 0), reverse=True)
                            if thumbs:
                                t_url = thumbs[0]["url"]
                        if not t_url:
                            t_url = ent.get("thumbnail") or ent.get("url") or ""
                        _add_i(t_url)
                res = _build_out()
                if res:
                    return res
    except Exception:
        pass

    return _build_out()

# [MYTUBE_HOOK:SHARE_NONCE_V176]
_SHARE_NONCES_MEM_V176 = None

def _share_nonce_file_v176():
    try:
        if "get_app_context" in globals():
            _c = get_app_context()
            if _c is not None:
                _fd = _c.getFilesDir()
                if _fd is not None:
                    return os.path.join(str(_fd.getAbsolutePath()), ".mytube_share_nonces_v176.json")
    except Exception:
        pass
    try:
        return os.path.join(os.path.dirname(os.path.abspath(__file__)), ".mytube_share_nonces_v176.json")
    except Exception:
        return ".mytube_share_nonces_v176.json"

def _consume_share_nonce_v176(nonce, ts_ms=0):
    global _SHARE_NONCES_MEM_V176
    _n = str(nonce or "").strip()
    try:
        _ts = int(ts_ms or 0)
    except Exception:
        _ts = 0
    if _ts > 0 and ((time.time() * 1000.0) - float(_ts)) > 25000.0:
        return False
    _p = _share_nonce_file_v176()
    if _SHARE_NONCES_MEM_V176 is None:
        _SHARE_NONCES_MEM_V176 = []
        try:
            if os.path.exists(_p):
                _d = json.loads(open(_p, encoding="utf-8").read())
                if isinstance(_d, list):
                    _SHARE_NONCES_MEM_V176 = [str(x) for x in _d[-80:]]
        except Exception:
            _SHARE_NONCES_MEM_V176 = []
    if _n:
        if _n in _SHARE_NONCES_MEM_V176:
            return False
        _SHARE_NONCES_MEM_V176.append(_n)
        _SHARE_NONCES_MEM_V176 = _SHARE_NONCES_MEM_V176[-80:]
        try:
            open(_p, "w", encoding="utf-8").write(json.dumps(_SHARE_NONCES_MEM_V176))
        except Exception:
            pass
    return True

def _is_screen_locked_v176():
    try:
        if globals().get("ANDROID_READY") and "get_app_context" in globals():
            _c = get_app_context()
            if _c is not None:
                from jnius import autoclass as _ac176, cast as _cs176
                _Ctx = _ac176("android.content.Context")
                _Km = _ac176("android.app.KeyguardManager")
                _km = _cs176(_Km, _c.getSystemService(_Ctx.KEYGUARD_SERVICE))
                if _km is not None:
                    return bool(_km.isKeyguardLocked())
    except Exception:
        pass
    return False

_BATCH_STORE_V85 = {}


def _build_headless_js_v85(target_url):
    import json as _j85
    t_json = _j85.dumps(str(target_url or ""))
    return r"""(function(){
try{
if(window.__mtInjected)return;
window.__mtInjected=true;
var TARGET=""" + t_json + r""";
var sent=false;
function emit(kind,data){
  if(sent)return;
  sent=true;
  try{window.__mtBridge.onResult(JSON.stringify({k:kind,d:data}));}catch(e){}
}
function looksLikeMediaJson(txt){
  if(!txt||txt.length<45)return false;
  var c=txt.trim()[0];
  if(c!=='{'&&c!=='[')return false;
  var l=txt.toLowerCase();
  var hasHost=(l.indexOf('cdninstagram')!==-1||l.indexOf('fbcdn')!==-1||l.indexOf('media.fastdl')!==-1||l.indexOf('rapidcdn')!==-1||l.indexOf('snapcdn')!==-1||l.indexOf('dl.')!==-1||l.indexOf('igram')!==-1||l.indexOf('sssinstagram')!==-1);
  var hasMedia=(l.indexOf('"url"')!==-1||l.indexOf('video')!==-1||l.indexOf('jpg')!==-1||l.indexOf('mp4')!==-1||l.indexOf('jpeg')!==-1);
  return hasHost&&hasMedia;
}
var origFetch=window.fetch;
if(origFetch){
  window.fetch=function(){
    return origFetch.apply(this,arguments).then(function(res){
      try{
        res.clone().text().then(function(txt){
          if(looksLikeMediaJson(txt))emit('JSON',txt);
        }).catch(function(){});
      }catch(e){}
      return res;
    });
  };
}
var origSend=XMLHttpRequest.prototype.send;
XMLHttpRequest.prototype.send=function(){
  this.addEventListener('load',function(){
    try{
      var txt=this.responseText||'';
      if(looksLikeMediaJson(txt))emit('JSON',txt);
    }catch(e){}
  });
  return origSend.apply(this,arguments);
};
var submitted=false,tries=0;
function trySubmit(){
  if(sent||submitted||tries>16)return;
  tries++;
  var inps=document.querySelectorAll('input[type="text"],input[type="url"],input[type="search"],input:not([type])');
  var inp=null;
  for(var i=0;i<inps.length;i++){
    var el=inps[i],tp=(el.type||'').toLowerCase();
    if(tp==='hidden'||tp==='checkbox'||tp==='radio'||el.disabled)continue;
    inp=el;break;
  }
  if(!inp){setTimeout(trySubmit,350);return;}
  try{
    var setter=Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype,'value').set;
    setter.call(inp,TARGET);
  }catch(e){inp.value=TARGET;}
  inp.dispatchEvent(new Event('input',{bubbles:true}));
  inp.dispatchEvent(new Event('change',{bubbles:true}));
  inp.dispatchEvent(new KeyboardEvent('keyup',{bubbles:true,key:'a'}));
  setTimeout(function(){
    if(sent||submitted)return;
    var form=inp.closest?inp.closest('form'):null;
    var btns=(form||document).querySelectorAll('button,input[type="submit"]');
    var btn=null;
    for(var j=0;j<btns.length;j++){
      var b=btns[j];
      var bt=((b.innerText||b.value||b.getAttribute('aria-label')||'')+'').toLowerCase().trim();
      if(bt.indexOf('paste')!==-1||bt.indexOf('clear')!==-1||bt.indexOf('close')!==-1||bt.indexOf('menu')!==-1||bt.indexOf('lang')!==-1)continue;
      if(b.type==='submit'||bt.indexOf('download')!==-1||bt.indexOf('search')!==-1||bt.indexOf('start')!==-1||bt.indexOf('get')!==-1||bt==='go'){
        btn=b;break;
      }
    }
    if(btn){submitted=true;btn.click();}
    else if(form){submitted=true;try{form.submit();}catch(e){}}
    else{setTimeout(trySubmit,400);}
  },380);
}
setTimeout(trySubmit,220);
var domStable=0,lastCount=0;
var poll=setInterval(function(){
  if(sent){clearInterval(poll);return;}
  var links=[],seenH={};
  var as=document.querySelectorAll('a[href]');
  for(var k=0;k<as.length;k++){
    var a=as[k],h=a.href||'',hl=h.toLowerCase();
    if(!h||h.indexOf('http')!==0||seenH[h])continue;
    if(hl.indexOf('play.google')!==-1||hl.indexOf('apple.com')!==-1||hl.indexOf('instagram.com/')!==-1||hl.indexOf('facebook.com')!==-1||hl.indexOf('twitter.com')!==-1||hl.indexOf('privacy')!==-1||hl.indexOf('terms')!==-1||hl.indexOf('contact')!==-1)continue;
    var hasDl=a.hasAttribute('download')||hl.indexOf('media.fastdl')!==-1||hl.indexOf('cdninstagram')!==-1||hl.indexOf('fbcdn')!==-1||hl.indexOf('rapidcdn')!==-1||hl.indexOf('snapcdn')!==-1||hl.indexOf('/get?')!==-1||hl.indexOf('dl.')!==-1;
    if(hasDl){
      seenH[h]=1;
      links.push({href:h,text:(a.innerText||'').trim().slice(0,45)});
    }
  }
  if(links.length>0){
    if(links.length===lastCount){
      domStable++;
      if(domStable>=2){clearInterval(poll);emit('DOM',links);}
    }else{lastCount=links.length;domStable=0;}
  }
},700);
}catch(e){}
})();"""


def _parse_headless_ig_payload_v85(raw_payload):
    items = []  # (media_type, ext, url, extra_title)
    seen = set()
    try:
        import json as _j85
        pkg = _j85.loads(raw_payload)
        kind = pkg.get("k")
        data = pkg.get("d")

        def _push(mtype, ext, u_str, stitle=""):
            cu = str(u_str or "").strip()
            if not cu.startswith("http"):
                return
            key = mtype + ":" + cu.split("#")[0]
            if key in seen:
                return
            seen.add(key)
            items.append((mtype, ext, cu, stitle))

        def _guess_type_ext(u_str, hint=""):
            h_only = str(hint or "").lower()
            u_only = str(u_str or "").lower()
            hl = h_only + " " + u_only
            if any(k in hl for k in (".mp4", "video", "type=mp4", "ext=mp4", "dl_mp4")) or re.search(r"\b(mp4|mov|webm)\b", h_only):
                return ("video", "mp4")
            if any(k in hl for k in (".mp3", ".m4a", "audio", "music", "song")) or re.search(r"\b(mp3|m4a|aac|opus)\b", h_only):
                return ("audio", "mp3" if ".mp3" in hl or re.search(r"\bmp3\b", h_only) else "m4a")
            if ".png" in u_only or re.search(r"\bpng\b", h_only):
                return ("photo", "png")
            if (".webp" in u_only or re.search(r"\bwebp\b", h_only)) and "jpg" not in hl and "jpeg" not in hl:
                return ("photo", "webp")
            return ("photo", "jpg")

        def _walk_json(obj):
            if isinstance(obj, list):
                for el in obj:
                    _walk_json(el)
                return
            if not isinstance(obj, dict):
                return
            # Standard FastDL / iGram / SSSInstagram item: {"url": [{"url": "...", "type": "jpg"|"mp4", ...}], "thumb": "..."}
            u_field = obj.get("url")
            if isinstance(u_field, list) and u_field:
                best = None
                for cand in u_field:
                    if isinstance(cand, dict) and str(cand.get("url") or "").startswith("http"):
                        best = cand
                        t_l = str(cand.get("type") or cand.get("ext") or cand.get("name") or "").lower()
                        if "mp4" in t_l or "video" in t_l or "hd" in t_l:
                            break
                if best is not None:
                    hint = f"{best.get('type','')} {best.get('ext','')} {best.get('name','')}"
                    mt, ex = _guess_type_ext(best["url"], hint)
                    _push(mt, ex, best["url"])
                    # Also check if a separate audio track exists in same url list
                    for cand in u_field:
                        if isinstance(cand, dict) and str(cand.get("url") or "").startswith("http"):
                            t_l = str(cand.get("type") or cand.get("ext") or cand.get("name") or "").lower()
                            if any(k in t_l for k in ("mp3", "m4a", "audio")):
                                _push("audio", "mp3" if "mp3" in t_l else "m4a", cand["url"])
                return
            if isinstance(u_field, str) and u_field.startswith("http"):
                hint = f"{obj.get('type','')} {obj.get('ext','')} {obj.get('name','')} {obj.get('media_type','')}"
                mt, ex = _guess_type_ext(u_field, hint)
                _push(mt, ex, u_field)
                return
            for k in ("data", "items", "medias", "media", "result", "links", "downloads"):
                if k in obj and isinstance(obj[k], (list, dict)):
                    _walk_json(obj[k])

        if kind == "JSON" and isinstance(data, str):
            _walk_json(_j85.loads(data))
        elif kind == "DOM" and isinstance(data, list):
            for el in data:
                if not isinstance(el, dict):
                    continue
                href = str(el.get("href") or "")
                txt = str(el.get("text") or "")
                mt, ex = _guess_type_ext(href, txt)
                _push(mt, ex, href)
    except Exception:
        pass
    return items


def _extract_ig_via_headless_v85(target_url):
    try:
        if "autoclass" not in globals() or "PythonActivity" not in globals():
            return []
        act = PythonActivity.mActivity
        if act is None:
            return []
        Extractor = autoclass("com.clipflowapps.clipflowsaver.HiddenIgExtractor")
        js = _build_headless_js_v85(target_url)
        for site in ("https://fastdl.app/en",):
            try:
                raw = str(Extractor.extract(act, site, js, 6) or "").strip()
                if raw:
                    parsed = _parse_headless_ig_payload_v85(raw)
                    if parsed:
                        return parsed
            except Exception:
                continue
    except Exception:
        pass
    return []


def _decode_snapsave_v86(raw_js):
    try:
        m = re.search(
            r'\}\s*\(\s*(["\'])((?:\\.|(?!\1).)+)\1\s*,\s*(\d+)\s*,\s*(["\'])((?:\\.|(?!\4).)+)\4\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*\)',
            raw_js,
            re.S,
        )
        if not m:
            return ""
        h = m.group(2).replace('\\"', '"').replace("\\'", "'").replace("\\\\", "\\")
        n = m.group(5)
        t = int(m.group(6))
        e = int(m.group(7))
        if e <= 0 or e >= len(n):
            return ""
        delim = n[e]
        alph = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ+/"
        out = bytearray()
        for chunk in h.split(delim):
            if not chunk:
                continue
            s = chunk
            for j, ch in enumerate(n):
                s = s.replace(ch, str(j))
            val = 0
            for ch in s:
                idx = alph.find(ch)
                if idx < 0:
                    val = -1
                    break
                val = val * e + idx
            if val < 0:
                continue
            b = val - t
            if 0 <= b <= 255:
                out.append(b)
        return out.decode("utf-8", errors="ignore")
    except Exception:
        return ""


def _unwrap_snapsave_jwt_v88(u):
    try:
        import base64 as _b64, json as _j88
        m_tok = re.search(r"[?&]token=([^&]+)", str(u or ""))
        if not m_tok:
            return str(u or "")
        parts = m_tok.group(1).split(".")
        if len(parts) < 2:
            return str(u or "")
        p = parts[1]
        p += "=" * (-len(p) % 4)
        payload = _j88.loads(_b64.urlsafe_b64decode(p).decode("utf-8", errors="ignore"))
        raw_u = str(payload.get("url") or "").strip()
        if raw_u.startswith("http"):
            return raw_u
    except Exception:
        pass
    return str(u or "")


def _extract_ig_via_snapsave_v86(target_url, shortcode=""):
    items = []  # (media_type, ext, url, extra_title)
    seen = set()
    try:
        import ssl, urllib.request, urllib.parse
        clean_u = str(target_url or "").strip()
        if shortcode:
            kind_seg = "reel" if any(k in clean_u.lower() for k in ("/reel/", "/reels/")) else "p"
            clean_u = f"https://www.instagram.com/{kind_seg}/{shortcode}/"

        ctx = _mt_verified_ssl_ctx()
        ua = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        body = urllib.parse.urlencode({"url": clean_u}).encode("utf-8")
        req = urllib.request.Request(
            "https://snapsave.app/action.php?lang=en",
            data=body,
            headers={
                "User-Agent": ua,
                "Content-Type": "application/x-www-form-urlencoded; charset=UTF-8",
                "Origin": "https://snapsave.app",
                "Referer": "https://snapsave.app/",
                "Accept": "*/*",
                "X-Requested-With": "XMLHttpRequest",
            },
            method="POST",
        )
        with urllib.request.urlopen(req, timeout=10, context=ctx) as resp:
            raw = resp.read(500000).decode("utf-8", errors="ignore")

        decoded = _decode_snapsave_v86(raw) or raw
        html_dec = (
            decoded.replace('\\"', '"')
            .replace("\\'", "'")
            .replace("\\/", "/")
            .replace("\\n", "\n")
            .replace("\\t", " ")
            .replace("&amp;", "&")
        )

        skip_hosts = (
            "snapsave.app", "play.google.com", "apps.apple.com",
            "instagram.com", "facebook.com", "twitter.com", "x.com",
            "t.me/", "youtube.com", "tiktok.com", "mailto:", "javascript:",
        )

        for m_a in re.finditer(r"<a\b([^>]*)>(.*?)</a>", html_dec, re.I | re.S):
            attrs, inner = m_a.group(1), m_a.group(2)
            m_href = re.search(r'href\s*=\s*(["\'])(https?://[^"\']+)\1', attrs, re.I)
            if not m_href:
                continue
            href = m_href.group(2).strip()
            hl = href.lower()
            if any(sh in hl for sh in skip_hosts):
                continue

            txt = re.sub(r"<[^>]+>", " ", inner)
            txt = re.sub(r"\s+", " ", txt).strip()
            tl = txt.lower()
            al = attrs.lower()

            is_dl = (
                any(k in hl for k in ("rapidcdn", "snapcdn", "cdninstagram", "fbcdn", "/d?token=", "/v2?", "dl."))
                or "download" in tl
                or "download" in al
                or "is-success" in al
            )
            if not is_dl:
                continue

            direct_u = _unwrap_snapsave_jwt_v88(href)
            dl_low = direct_u.lower()

            if any(k in dl_low for k in (".mp4", "mime_type=video", "type=mp4", "ext=mp4")):
                mtype, ext = "video", "mp4"
            elif any(k in tl for k in ("video", "mp4", "1080", "720", "480", "hd")) and "photo" not in tl and "image" not in tl and ".jpg" not in dl_low and ".jpeg" not in dl_low and ".webp" not in dl_low:
                mtype, ext = "video", "mp4"
            elif any(k in tl for k in ("audio", "mp3", "music", "song")) or any(k in dl_low for k in (".mp3", ".m4a")):
                mtype, ext = "audio", ("mp3" if "mp3" in tl or ".mp3" in dl_low else "m4a")
            else:
                mtype, ext = "photo", ("png" if ".png" in dl_low else ("webp" if ".webp" in dl_low and "dst-jpg" not in dl_low else "jpg"))

            fname_key = direct_u.split("?")[0].rsplit("/", 1)[-1] or direct_u
            key = mtype + ":" + fname_key
            if key in seen:
                continue
            seen.add(key)
            items.append((mtype, ext, direct_u, ""))
    except Exception:
        pass
    return items


def _post_done_notif_v87(title, body_text, file_path=""):
    try:
        ctx = get_app_context() if "get_app_context" in globals() else None
        if ctx is None and "PythonActivity" in globals():
            ctx = PythonActivity.mActivity
        if ctx is not None:
            _t = str(title or "Download Complete!")
            _b = str(body_text or "")
            _fp = str(file_path or "")
            if "DownloadServiceCls" in globals() and DownloadServiceCls is not None:
                DownloadServiceCls.postDoneNotif(ctx, _t, _b, _fp)
                return True
            from jnius import autoclass as _ac88
            _Svc88 = _ac88("com.clipflowapps.clipflowsaver.DownloadKeepAliveService")
            _Svc88.postDoneNotif(ctx, _t, _b, _fp)
            return True
    except Exception:
        pass
    return False
def _clean_clip_v89(txt):
    try:
        s = str(txt or "").strip()
        if not s:
            return ""
        # Ignore multi-line shell/Python scripts copied for Termux
        if len(s) > 350 or ("\n" in s and any(k in s for k in ("import ", "def ", "python3", "EOF", "subprocess", "termux-", "urllib."))):
            return ""
        # Ignore placeholder template URLs like https://www.instagram.com/{kind_seg}/{shortcode}/
        if any(ch in s for ch in ("{", "}", "<", ">", "`")):
            return ""
        return s
    except Exception:
        return ""


def _clear_progress_v89(job_id, clear_fg=True):
    try:
        cancel_job_notif(job_id)
    except Exception:
        pass
    try:
        ctx = get_app_context() if "get_app_context" in globals() else None
        if ctx is None and "PythonActivity" in globals():
            ctx = PythonActivity.mActivity
        if ctx is not None:
            _svc = DownloadServiceCls if ("DownloadServiceCls" in globals() and DownloadServiceCls is not None) else None
            if _svc is None and "autoclass" in globals():
                _svc = autoclass("com.clipflowapps.clipflowsaver.DownloadKeepAliveService")
            if _svc is not None and hasattr(_svc, "clearProgressNotif"):
                _svc.clearProgressNotif(ctx, int(job_id or 0), bool(clear_fg))
    except Exception:
        pass
    if clear_fg:
        try:
            stop_fg_download_service()
        except Exception:
            pass


def _fmt_size_v84(n):
    try:
        n = int(n or 0)
        if n <= 0:
            return ""
        if n >= 1024 * 1024:
            return f"~{n / (1024 * 1024):.1f} MB"
        return f"~{max(1, int(round(n / 1024.0)))} KB"
    except Exception:
        return ""


def _probe_media_size_v84(url, headers=None, fast_only=False):
    try:
        import ssl, urllib.request
        ssl_ctx = _mt_verified_ssl_ctx()
        u_low = str(url or "").lower()
        is_ext_cdn = any(d in u_low for d in ("rapidcdn", "snapsave", "snapcdn"))
        hdrs = {
            "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
            "Referer": "https://snapsave.app/" if is_ext_cdn else "https://www.instagram.com/",
        }
        if headers:
            for k, v in headers.items():
                if k.lower() == "user-agent" or (k.lower() == "cookie" and not is_ext_cdn):
                    hdrs[k] = v
        try:
            req = urllib.request.Request(url, headers=hdrs, method="HEAD")
            with urllib.request.urlopen(req, timeout=2, context=ssl_ctx) as r:
                cl = int(r.headers.get("Content-Length") or 0)
                if cl > 0:
                    return cl
        except Exception:
            pass
        if fast_only:
            return 0
        try:
            rh = dict(hdrs)
            rh["Range"] = "bytes=0-0"
            req2 = urllib.request.Request(url, headers=rh)
            with urllib.request.urlopen(req2, timeout=2, context=ssl_ctx) as r2:
                cr = str(r2.headers.get("Content-Range") or "")
                m_cr = re.search(r"/(\d+)\s*$", cr)
                if m_cr:
                    return int(m_cr.group(1))
                cl2 = int(r2.headers.get("Content-Length") or 0)
                if cl2 > 1:
                    return cl2
        except Exception:
            pass
    except Exception:
        pass
    return 0


def _build_media_meta_v84(v_items, mp3_items):
    n_vid = 0
    n_pho = 0
    n_aud = 0
    n_oth = 0
    has_song_lbl = False
    for it in list(v_items or []) + list(mp3_items or []):
        try:
            if len(it) > 2 and str(it[2] or "").startswith("__batch__|"):
                continue
            k = str(it[0] or "").lower()
            lbl = str(it[1] or "").lower()
            ext = str(it[5] or "").lower() if len(it) > 5 else ""
        except Exception:
            continue
        if k in ("audio", "mp3") or ext in ("mp3", "m4a", "m4", "m4b", "m4r", "aac", "opus", "wav", "ogg", "flac") or "song" in lbl:
            n_aud += 1
            if "song" in lbl:
                has_song_lbl = True
        elif k in ("v", "video") or ext in ("mp4", "mkv", "webm", "mov", "m4v"):
            n_vid += 1
        elif k in ("photo", "image") or ext in ("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic"):
            n_pho += 1
        else:
            n_oth += 1
    parts = []
    if n_vid:
        parts.append(f"{n_vid} Video")
    if n_pho:
        parts.append(f"{n_pho} Photo" if n_pho == 1 else f"{n_pho} Photos")
    if n_aud:
        if has_song_lbl:
            parts.append(f"{n_aud} Song" if n_aud == 1 else f"{n_aud} Songs")
        else:
            parts.append(f"{n_aud} MP3")
    if n_oth:
        parts.append(f"{n_oth} File" if n_oth == 1 else f"{n_oth} Files")
    return " • ".join(parts) if parts else f"{len(v_items or [])} Video • {len(mp3_items or [])} MP3"


def extract_instagram_photos(url):
    raw_items = []  # (media_type, ext, url, extra_title, known_size)
    seen = set()
    song_meta = []
    try:
        import json, ssl, urllib.request, urllib.parse
        from concurrent.futures import ThreadPoolExecutor, as_completed

        u = resolve_instagram_share_url(url) if "resolve_instagram_share_url" in globals() else str(url or "").strip()
        low = u.lower()
        if "instagram.com" not in low and "instagr.am" not in low:
            return []

        ssl_ctx = _mt_verified_ssl_ctx()
        headers = {
            "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
            "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language": "en-US,en;q=0.9",
        }
        _ig_ck = get_webview_cookie_header("https://www.instagram.com/")
        _csrf = ""
        if _ig_ck:
            headers["Cookie"] = _ig_ck
            m_cs = re.search(r"(?:^|;\s*)csrftoken=([^;]+)", _ig_ck)
            if m_cs:
                _csrf = m_cs.group(1).strip()

        is_reel_url = any(k in low for k in ("/reel/", "/reels/", "/tv/", "/share/reel/"))
        post_is_video = [is_reel_url]

        m_sc = re.search(r"/(?:p|reel|reels|tv)/([A-Za-z0-9_-]{5,20})", u)
        if not m_sc:
            try:
                req0 = urllib.request.Request(u, headers=headers)
                with urllib.request.urlopen(req0, timeout=6, context=ssl_ctx) as resp0:
                    final_u = resp0.geturl() or u
                    if any(k in final_u.lower() for k in ("/reel/", "/reels/", "/tv/")):
                        is_reel_url = True
                        post_is_video[0] = True
                    m_sc = re.search(r"/(?:p|reel|reels|tv)/([A-Za-z0-9_-]{5,20})", final_u)
            except Exception:
                pass
        shortcode = m_sc.group(1) if m_sc else ""

        def _clean_u(raw_u):
            cu = str(raw_u or "").strip()
            for _ in range(3):
                cu = (
                    cu.replace("\\\\/", "/")
                    .replace("\\/", "/")
                    .replace("\\u0026", "&")
                    .replace("\\\\u0026", "&")
                    .replace("&amp;", "&")
                )
            return cu.rstrip("\\")

        def _add_vid(vid_u):
            cu = _clean_u(vid_u)
            if not cu.startswith("http"):
                return
            if any(b in cu.lower() for b in ("blank.", "sprite", "rsrc.php")):
                return
            fname = cu.split("?")[0].rsplit("/", 1)[-1]
            key = "v:" + (fname or cu.split("?")[0])
            if key in seen:
                return
            seen.add(key)
            raw_items.append(("video", "mp4", cu, "", 0))

        def _add_aud(aud_u, song_title="", known_sz=0, force_ext=""):
            cu = _clean_u(aud_u)
            if not cu.startswith("http"):
                return
            if any(b in cu.lower() for b in ("blank.", "sprite", "rsrc.php")):
                return
            fname = cu.split("?")[0].rsplit("/", 1)[-1]
            key = "a:" + (fname or cu.split("?")[0])
            if key in seen:
                return
            seen.add(key)
            pl = cu.split("?")[0].lower()
            ext = force_ext or ("mp3" if pl.endswith(".mp3") else "m4a")
            st = re.sub(r"\s+", " ", str(song_title or "")).strip()[:24]
            raw_items.append(("audio", ext, cu, st, int(known_sz or 0)))

        def _note_song_meta(title, artist=""):
            t = re.sub(r"\s+", " ", str(title or "")).strip()
            a = re.sub(r"\s+", " ", str(artist or "")).strip()
            if not t or t.lower() in ("original audio", "audio", "unknown", "null", "none"):
                return
            if (t, a) not in song_meta:
                song_meta.append((t, a))

        def _is_good_img(img_u):
            if not img_u or not img_u.startswith("http"):
                return False
            il = img_u.lower()
            bad = (
                "static.cdninstagram.com", "/rsrc.php/", "profile_pic",
                "t51.2885-19", "s150x150", "s320x320", "s240x240",
                "p150x150", "p240x240", "p320x320",
                "emoji", "favicon", "sprite", "blank.gif",
            )
            if any(b in il for b in bad):
                return False
            return ("cdninstagram.com" in il) or ("fbcdn.net" in il) or any(e in il for e in (".jpg", ".jpeg", ".png", ".webp"))

        _seen_pk_v171 = {}
        def _add_img(img_u):
            if is_reel_url:
                return
            cu = _clean_u(img_u)
            if not _is_good_img(cu):
                return
            pl = cu.split('?')[0].lower()
            ext = "png" if pl.endswith(".png") else ("webp" if pl.endswith(".webp") and "dst-jpg" not in cu.lower() else "jpg")
            _pk171 = _dedup_photo_key_v171(cu)
            _sc171 = _photo_res_score_v171(cu)
            if _pk171 and _pk171 in _seen_pk_v171:
                _old_i171, _old_s171 = _seen_pk_v171[_pk171]
                if _sc171 > _old_s171 and 0 <= _old_i171 < len(raw_items):
                    raw_items[_old_i171] = ("photo", ext, cu, "", 0)
                    _seen_pk_v171[_pk171] = (_old_i171, _sc171)
                return
            fname = cu.split('?')[0].rsplit('/', 1)[-1]
            key = 'i:' + (fname or cu.split('?')[0])
            if key in seen:
                return
            seen.add(key)
            raw_items.append(("photo", ext, cu, "", 0))
            if _pk171:
                _seen_pk_v171[_pk171] = (len(raw_items) - 1, _sc171)
        def _extract_music_from_obj(obj):
            if not isinstance(obj, dict):
                return
            for attr_k in ("clips_music_attribution_info", "music_attribution_info"):
                ma = obj.get(attr_k)
                if isinstance(ma, dict):
                    _note_song_meta(ma.get("song_name") or ma.get("title"), ma.get("artist_name"))
            for meta_key in ("music_metadata", "clips_metadata"):
                mm = obj.get(meta_key)
                if not isinstance(mm, dict):
                    continue
                mi = mm.get("music_info")
                if isinstance(mi, dict):
                    mai = mi.get("music_asset_info") or mi
                    if isinstance(mai, dict):
                        stitle = mai.get("title") or mai.get("song_name") or ""
                        sart = mai.get("display_artist") or mai.get("artist_name") or ""
                        _note_song_meta(stitle, sart)
                        for uk in ("progressive_download_url", "fast_start_progressive_download_url", "audio_url"):
                            if mai.get(uk):
                                _add_aud(mai.get(uk), stitle)
                                break
                osi = mm.get("original_sound_info")
                if isinstance(osi, dict):
                    stitle = osi.get("original_audio_title") or "Original Audio"
                    for uk in ("progressive_download_url", "fast_start_progressive_download_url", "audio_url"):
                        if osi.get(uk):
                            _add_aud(osi.get(uk), stitle)
                            break

        def _walk_media_node(node):
            if not isinstance(node, dict):
                return
            _extract_music_from_obj(node)
            sidecar = node.get("edge_sidecar_to_children")
            if isinstance(sidecar, dict) and sidecar.get("edges"):
                for ed in sidecar.get("edges") or []:
                    if isinstance(ed, dict) and isinstance(ed.get("node"), dict):
                        _walk_media_node(ed["node"])
                return
            cm = node.get("carousel_media")
            if isinstance(cm, list) and cm:
                for item in cm:
                    _walk_media_node(item)
                return
            is_vid_node = bool(
                node.get("is_video")
                or node.get("media_type") == 2
                or str(node.get("__typename", "")).lower() == "graphvideo"
                or node.get("video_url")
                or node.get("video_versions")
            )
            if is_vid_node:
                post_is_video[0] = True
            if node.get("video_url"):
                _add_vid(node.get("video_url"))
                return
            vvs = node.get("video_versions")
            if isinstance(vvs, list) and vvs:
                best_v = max(
                    (v for v in vvs if isinstance(v, dict) and v.get("url")),
                    key=lambda v: int(v.get("width") or 0) * int(v.get("height") or 0),
                    default=None,
                )
                if best_v:
                    _add_vid(best_v.get("url"))
                    return
            if is_vid_node:
                return
            if node.get("display_url"):
                _add_img(node.get("display_url"))
                return
            iv2 = node.get("image_versions2")
            if isinstance(iv2, dict):
                cands = iv2.get("candidates")
                if isinstance(cands, list) and cands:
                    best_c = max(
                        (c for c in cands if isinstance(c, dict) and c.get("url")),
                        key=lambda c: int(c.get("width") or 0) * int(c.get("height") or 0),
                        default=None,
                    )
                    if best_c:
                        _add_img(best_c.get("url"))

        def _parse_embed_html(html):
            if not html:
                return
            for m_ctx in re.finditer(r'"contextJSON"\s*:\s*"((?:\\.|[^"\\])+)"', html):
                try:
                    decoded = json.loads('"' + m_ctx.group(1) + '"')
                    ctx_obj = json.loads(decoded)
                    gql = ctx_obj.get("gql_data") if isinstance(ctx_obj, dict) else None
                    sm = gql.get("shortcode_media") if isinstance(gql, dict) else None
                    if isinstance(sm, dict):
                        if (sm.get("is_video") or str(sm.get("__typename", "")).lower() == "graphvideo") and not sm.get("edge_sidecar_to_children"):
                            post_is_video[0] = True
                        _walk_media_node(sm)
                except Exception:
                    pass

            norm = html.replace('\\"', '"')
            norm_compact = norm.replace(" ", "").lower()

            for apat in (
                r'"progressive_download_url"\s*:\s*"(https?:[^"]+)"',
                r'"fast_start_progressive_download_url"\s*:\s*"(https?:[^"]+)"',
                r'"audio_url"\s*:\s*"(https?:[^"]+)"',
            ):
                for m in re.finditer(apat, norm, re.I):
                    _add_aud(m.group(1), "")

            m_sn = re.search(r'"song_name"\s*:\s*"([^"\\]{2,60})"', norm)
            m_an = re.search(r'"artist_name"\s*:\s*"([^"\\]{2,60})"', norm)
            if m_sn:
                _note_song_meta(m_sn.group(1), m_an.group(1) if m_an else "")

            for vpat in (
                r'"video_url"\s*:\s*"(https?:[^"]+)"',
                r'"playable_url_quality_hd"\s*:\s*"(https?:[^"]+)"',
                r'"playable_url"\s*:\s*"(https?:[^"]+)"',
                r'"contentUrl"\s*:\s*"(https?:[^"]+\.mp4[^"]*)"',
                r'property=["\']og:video(?::secure_url)?["\'][^>]+content=["\'](https?:[^"\']+)["\']',
                r'<video[^>]+src=["\'](https?:[^"\']+)["\']',
            ):
                for m in re.finditer(vpat, norm, re.I):
                    post_is_video[0] = True
                    _add_vid(m.group(1))

            has_sidecar = "edge_sidecar_to_children" in norm or "carousel_media" in norm
            if not has_sidecar:
                visible_html = re.sub(r"<(script|style)\b[^>]*>.*?</\1>", " ", html, flags=re.I | re.S).lower()
                vis_vid_markers = (
                    "<video", "videospriteplaybutton", "embedvideo",
                    'data-media-type="graphvideo"', "data-media-type='graphvideo'",
                    ">watch on instagram<", ">watch more on instagram<",
                )
                json_vid_markers = ('"is_video":true', '"__typename":"graphvideo"')
                if any(vm in visible_html for vm in vis_vid_markers) or any(jm in norm_compact for jm in json_vid_markers):
                    post_is_video[0] = True

            if post_is_video[0] and not has_sidecar:
                return
            if any(x[0] in ("photo", "video") for x in raw_items):
                return

            side_pos = norm.find("edge_sidecar_to_children")
            if side_pos != -1:
                for m in re.finditer(r'"display_url"\s*:\s*"(https?:[^"]+)"', norm[side_pos:], re.I):
                    _add_img(m.group(1))
            if not any(x[0] == "photo" for x in raw_items):
                for pat in (
                    r'"display_url"\s*:\s*"(https?:[^"]+)"',
                    r'class="[^"]*EmbeddedMediaImage[^"]*"[^>]+src="(https?:[^"]+)"',
                    r'src="(https?:[^"]+)"[^>]+class="[^"]*EmbeddedMediaImage[^"]*"',
                    r'property=["\']og:image["\'][^>]+content=["\'](https?:[^"\']+)["\']',
                ):
                    for m in re.finditer(pat, norm, re.I):
                        _add_img(m.group(1))
                    if any(x[0] == "photo" for x in raw_items):
                        break

        # Layer 1 (FAST PARALLEL): Run SnapSave + Public Embed simultaneously!
        def _fetch_embed_once():
            if not shortcode:
                return ""
            ep = (
                f"https://www.instagram.com/reel/{shortcode}/embed/captioned/"
                if is_reel_url
                else f"https://www.instagram.com/p/{shortcode}/embed/captioned/"
            )
            try:
                req = urllib.request.Request(ep, headers=headers)
                with urllib.request.urlopen(req, timeout=5, context=ssl_ctx) as resp:
                    return resp.read(1500000).decode("utf-8", errors="ignore")
            except Exception:
                return ""

        ss_items = []
        embed_html = ""
        ex_p = ThreadPoolExecutor(max_workers=2)
        try:
            f_ss = ex_p.submit(_extract_ig_via_snapsave_v86, u, shortcode)
            f_em = ex_p.submit(_fetch_embed_once)
            try:
                ss_items = f_ss.result(timeout=8) or []
            except Exception:
                ss_items = []
            try:
                embed_html = f_em.result(timeout=(0.4 if ss_items else 5.0)) or ""
            except Exception:
                embed_html = ""
        finally:
            ex_p.shutdown(wait=False, cancel_futures=True)

        if embed_html:
            _parse_embed_html(embed_html)

        # If Embed returned nothing (Jio block), use SnapSave results immediately
        if (not any(x[0] in ("photo", "video") for x in raw_items)) and ss_items:
            for (_smt, _sext, _su, _sst) in ss_items:
                _skey = f"ss:{_smt}:{_su.split('#')[0]}"
                if _skey not in seen:
                    seen.add(_skey)
                    raw_items.append((_smt, _sext, _su, _sst, 0))

        # Layer 2 (Only if both SnapSave & Embed returned nothing): Headless fallback
        if not any(x[0] in ("photo", "video") for x in raw_items):
            if "_extract_ig_via_headless_v85" in globals():
                _hl_items = _extract_ig_via_headless_v85(u)
                for (_hmt, _hext, _hu, _hst) in _hl_items:
                    _hkey = f"hl:{_hmt}:{_hu.split('#')[0]}"
                    if _hkey not in seen:
                        seen.add(_hkey)
                        raw_items.append((_hmt, _hext, _hu, _hst, 0))

        # Layer 3 (Attached Song Resolver if Embed exposed song_name)
        if any(x[0] == "photo" for x in raw_items) and (not any(x[0] == "audio" for x in raw_items)) and song_meta:
            try:
                import yt_dlp as _ytd_s
                st, sa = song_meta[0]
                q = f"{st} {sa} audio".strip()
                with _ytd_s.YoutubeDL({
                    "quiet": True, "no_warnings": True, "noplaylist": True,
                    "nocheckcertificate": True, "socket_timeout": 4,
                    "format": "bestaudio[ext=m4a]/bestaudio",
                }) as _ydl_s:
                    _info_s = _ydl_s.extract_info(f"ytsearch1:{q}", download=False)
                    _ent = (_info_s.get("entries") or [None])[0] if isinstance(_info_s, dict) else None
                    if isinstance(_ent, dict) and _ent.get("url"):
                        _sz = int(_ent.get("filesize") or _ent.get("filesize_approx") or 0)
                        _ext_s = str(_ent.get("ext") or "m4a").lower()
                        if _ext_s not in ("m4a", "mp3", "aac", "opus", "ogg", "wav"):
                            _ext_s = "m4a"
                        _add_aud(_ent["url"], st, known_sz=_sz, force_ext=_ext_s)
            except Exception:
                pass

        if not raw_items:
            return []

        # Fast capped concurrent file-size probe (MAX 2.2 seconds total!)
        sizes = [int(it[4] or 0) for it in raw_items]
        need_probe = [i for i, sz in enumerate(sizes) if sz <= 0]
        if need_probe:
            fast_only = len(need_probe) > 4
            ex_sz = ThreadPoolExecutor(max_workers=min(12, len(need_probe)))
            try:
                fmap = {ex_sz.submit(_probe_media_size_v84, raw_items[i][2], headers, fast_only): i for i in need_probe}
                for fut in as_completed(fmap, timeout=2.2):
                    idx_f = fmap[fut]
                    try:
                        sizes[idx_f] = fut.result(timeout=0.1)
                    except Exception:
                        sizes[idx_f] = 0
            except Exception:
                pass
            finally:
                ex_sz.shutdown(wait=False, cancel_futures=True)

        tot_v = sum(1 for x in raw_items if x[0] == "video")
        tot_p = sum(1 for x in raw_items if x[0] == "photo")
        tot_a = sum(1 for x in raw_items if x[0] == "audio")
        iv = ip = ia = 0
        results = []
        for (mtype, ext, media_u, stitle, _ksz), sz in zip(raw_items, sizes):
            sz_txt = _fmt_size_v84(sz)
            ext_u = ext.upper()
            if mtype == "video":
                iv += 1
                base = f"Video {iv}" if tot_v > 1 else "Video"
                lbl = f"{base} (HD {ext_u} {sz_txt})" if sz_txt else f"{base} (HD {ext_u})"
            elif mtype == "audio":
                ia += 1
                base = f"Song: {stitle}" if stitle else (f"Post Song {ia}" if tot_a > 1 else "Post Song")
                lbl = f"{base} ({ext_u} {sz_txt})" if sz_txt else f"{base} ({ext_u})"
            else:
                ip += 1
                base = f"Photo {ip}" if tot_p > 1 else "Photo"
                lbl = f"{base} (HD {ext_u} {sz_txt})" if sz_txt else f"{base} (HD {ext_u})"
            results.append((lbl, ext, media_u))
        return results
    except Exception:
        return []

SUPPORTED_MEDIA_DOMAINS = (
    ("youtube.com", "YouTube"),
    ("youtu.be", "YouTube"),
    ("instagram.com", "Instagram"),
    ("instagr.am", "Instagram"),
    ("facebook.com", "Facebook"),
    ("fb.watch", "Facebook"),
    ("fb.com", "Facebook"),
    ("twitter.com", "X / Twitter"),
    ("x.com", "X / Twitter"),
    ("tiktok.com", "TikTok"),
    ("pinterest.com", "Pinterest"),
    ("pin.it", "Pinterest"),
    ("reddit.com", "Reddit"),
    ("redd.it", "Reddit"),
    ("threads.net", "Threads"),
    ("threads.com", "Threads"),
    ("snapchat.com", "Snapchat"),
    ("sharechat.com", "ShareChat"),
    ("mojapp.in", "Moj"),
    ("myjosh.in", "Josh"),
    ("vimeo.com", "Vimeo"),
    ("dailymotion.com", "Dailymotion"),
    ("dai.ly", "Dailymotion"),
    ("soundcloud.com", "SoundCloud"),
    ("twitch.tv", "Twitch"),
    ("streamable.com", "Streamable"),
    ("rumble.com", "Rumble"),
    ("likee.video", "Likee"),
    ("linkedin.com", "LinkedIn"),
    ("imgur.com", "Imgur"),
    ("tumblr.com", "Tumblr"),
    ("bilibili.com", "Bilibili"),
    ("ok.ru", "OK.ru"),
    ("vk.com", "VK"),
    ("drive.google.com", "Google Drive"),
    ("terabox.com", "TeraBox"),
    ("teraboxapp.com", "TeraBox"),
    ("1024terabox.com", "TeraBox"),
    ("1024tera.com", "TeraBox"),
    ("terasharelink.com", "TeraBox"),
    ("teraboxlink.com", "TeraBox"),
    ("teraboxurl.com", "TeraBox"),
    ("nephobox.com", "TeraBox"),
    ("freeterabox.com", "TeraBox"),
    ("mirrobox.com", "TeraBox"),
    ("4funbox.com", "TeraBox"),
    ("momerybox.com", "TeraBox"),
    ("tibibox.com", "TeraBox"),
    ("terafileshare.com", "TeraBox"),
    ("dubox.com", "TeraBox"),
    ("terabox.app", "TeraBox"),
    ("1024terabox.app", "TeraBox"),
    ("terabox.club", "TeraBox"),
    ("terabox.fun", "TeraBox"),
    ("teraboxshare.com", "TeraBox"),
    ("terasharefile.com", "TeraBox"),
    ("terashareus.com", "TeraBox"),
    ("terabox.to", "TeraBox"),
    ("terabox.me", "TeraBox"),
    ("terabox.cc", "TeraBox"),
    ("terabox.xyz", "TeraBox"),
    ("terabox.online", "TeraBox"),
    ("terabox.live", "TeraBox"),
    ("terabox.site", "TeraBox"),
    ("terabox.pro", "TeraBox"),
    ("terabox.vip", "TeraBox"),
    ("terabox.co", "TeraBox"),
    ("terabox.net", "TeraBox"),
    ("terabox.org", "TeraBox"),
    ("1024terabox.net", "TeraBox"),
    ("1024tera.app", "TeraBox"),
    ("1024tera.co", "TeraBox"),
    ("teraboxapp.net", "TeraBox"),
    ("teraboxlink.net", "TeraBox"),
    ("terasharelink.net", "TeraBox"),
    ("teraboxurl.net", "TeraBox"),
    ("teraboxshare.net", "TeraBox"),
    ("teraboxfile.com", "TeraBox"),
    ("teraboxfast.com", "TeraBox"),
    ("terashare.com", "TeraBox"),
    ("terabox1024.com", "TeraBox"),
    ("teraboxdl.com", "TeraBox"),
    ("teralink.me", "TeraBox"),
    ("diskwala.com", "DiskWala"),
    ("diskwala.app", "DiskWala"),
    ("dwala.app", "DiskWala"),
)

DIRECT_MEDIA_EXTS = (
    ".mp4", ".mkv", ".webm", ".mov", ".m4v", ".m3u8",
    ".mp3", ".m4a", ".m4", ".m4b", ".m4r", ".aac", ".wav", ".ogg", ".opus", ".flac",
    ".jpg", ".jpeg", ".png", ".webp", ".gif", ".pdf",
)

import hashlib as _hl_v309
import shutil as _shutil_v309

_MT_RESUME_PRUNE_AT_V309 = [0.0]

def _mt_resume_cache_dir_v309(fallback_path=""):
    for cand in ("/sdcard/Download/MyTube/.resume_cache", os.path.join(os.path.dirname(str(fallback_path or "")), ".mt_resume_cache")):
        if not cand or cand == ".mt_resume_cache": continue
        try:
            os.makedirs(cand, exist_ok=True)
            nm = os.path.join(cand, ".nomedia")
            if not os.path.exists(nm):
                try: open(nm, "wb").close()
                except Exception: pass
            return cand
        except Exception: continue
    return ""

def _mt_prune_resume_cache_v309(rc_dir):
    now = time.time()
    if (not rc_dir) or (now - _MT_RESUME_PRUNE_AT_V309[0]) < 600.0: return
    _MT_RESUME_PRUNE_AT_V309[0] = now
    try:
        cut = now - (72.0 * 3600.0)
        for fn in os.listdir(rc_dir):
            if fn.endswith((".mtpart", ".mtpart.json", ".tmp")):
                fp = os.path.join(rc_dir, fn)
                try:
                    if os.path.getmtime(fp) < cut: os.remove(fp)
                except Exception: pass
    except Exception: pass

def _is_suno_url_v309(url):
    try:
        from urllib.parse import urlparse
        h = (urlparse(str(url or "").strip()).hostname or "").lower().strip(".")
        return h in ("suno.com", "www.suno.com", "suno.ai", "www.suno.ai", "app.suno.ai") or h.endswith(".suno.com") or h.endswith(".suno.ai")
    except Exception: return False

def _extract_suno_direct_v309(url, custom_headers=None):
    import html as _shtml
    if not _is_suno_url_v309(url): return None
    ua = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    hdrs = {"User-Agent": ua, "Accept": "text/html,application/xhtml+xml,*/*;q=0.8", "Accept-Language": "en-US,en;q=0.9"}
    if custom_headers:
        for _k, _v in dict(custom_headers).items():
            if _k and _v: hdrs[_k] = str(_v)
    ctx = _make_tls_ctx_v26()
    final_url, html_s = str(url).strip(), ""
    try:
        with _ur_v26.urlopen(_ur_v26.Request(final_url, headers=hdrs), timeout=12, context=ctx) as pr:
            final_url = str(pr.geturl() or final_url)
            html_s = pr.read(655360).decode("utf-8", errors="ignore")
    except Exception: pass

    uuid_rx = re.compile(r"\b([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})\b")
    song_id = ""
    m_u = uuid_rx.search(final_url)
    if m_u: song_id = m_u.group(1).lower()
    elif html_s:
        for pat in (r"cdn[12]\.suno\.ai/([0-9a-fA-F-]{36})\.(?:mp3|mp4)", r"suno\.(?:com|ai)/song/([0-9a-fA-F-]{36})", r'"id"\s*:\s*"([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})"'):
            m2 = re.search(pat, html_s, re.I)
            if m2: song_id = m2.group(1).lower(); break

    def _unesc(s):
        return _shtml.unescape(str(s or "")).replace("\\/", "/").replace("\\u002F", "/").replace("\\u002f", "/").replace("\\u0026", "&").strip()
    def _meta(prop):
        if not html_s: return ""
        for pat in (rf'<meta[^>]+(?:property|name)=["\']{re.escape(prop)}["\'][^>]+content=["\']([^"\']+)["\']', rf'<meta[^>]+content=["\']([^"\']+)["\'][^>]+(?:property|name)=["\']{re.escape(prop)}["\']'):
            mm = re.search(pat, html_s, re.I)
            if mm and mm.group(1).strip(): return _unesc(mm.group(1))
        return ""
    def _jstr(key):
        if not html_s: return ""
        m = re.search(rf'\\?"{re.escape(key)}\\?"\s*:\s*\\?"(https?:[^"\\]+)\\?"', html_s)
        return _unesc(m.group(1)) if m else ""

    title = _meta("og:title") or _meta("twitter:title")
    if not title and html_s:
        mt = re.search(r"<title[^>]*>([^<]+)</title>", html_s, re.I)
        if mt: title = _unesc(mt.group(1))
    if title: title = re.sub(r"\s*\|\s*Suno\b.*$", "", title, flags=re.I).strip()
    if not title or title.lower() in ("suno", "suno ai"): title = f"Suno AI Song {song_id[:8]}" if song_id else "Suno AI Song"
    thumb = _meta("og:image") or _jstr("image_large_url") or _jstr("image_url") or (f"https://cdn2.suno.ai/image_{song_id}.jpeg" if song_id else "")

    aud_cands = [c for c in (_meta("og:audio"), _jstr("audio_url"), (f"https://cdn1.suno.ai/{song_id}.mp3" if song_id else "")) if c and c.startswith("http")]
    vid_cands = [c for c in (_meta("og:video"), _meta("og:video:secure_url"), _jstr("video_url"), (f"https://cdn1.suno.ai/{song_id}.mp4" if song_id else "")) if c and c.startswith("http")]

    def _probe_cdn(c_url):
        try:
            rq = _ur_v26.Request(c_url, headers={"User-Agent": ua, "Referer": "https://suno.com/", "Range": "bytes=0-0"})
            with _ur_v26.urlopen(rq, timeout=7, context=ctx) as pr:
                if int(getattr(pr, "status", 200) or 200) not in (200, 206) or str(pr.headers.get("Content-Type") or "").lower().startswith("text/html"):
                    return False, 0, c_url
                sz = 0
                cr = str(pr.headers.get("Content-Range") or "")
                if "/" in cr and cr.rsplit("/", 1)[-1].strip().isdigit(): sz = int(cr.rsplit("/", 1)[-1].strip())
                elif str(pr.headers.get("Content-Length") or "").strip().isdigit(): sz = int(str(pr.headers.get("Content-Length")).strip())
                return True, sz, str(pr.geturl() or c_url)
        except Exception: return False, 0, c_url

    v_items, mp3_items = [], []
    for au in dict.fromkeys(aud_cands):
        ok, sz, res_u = _probe_cdn(au)
        if ok:
            a_ext = "m4a" if ".m4a" in res_u.lower().split("?", 1)[0] else ("wav" if ".wav" in res_u.lower().split("?", 1)[0] else "mp3")
            mp3_items.append(("audio", f"Suno Original {a_ext.upper()}{fmt_size(sz)}", f"__file__|{a_ext}|{res_u}", False, None, a_ext, 0)); break
    for vu in dict.fromkeys(vid_cands):
        ok, sz, res_u = _probe_cdn(vu)
        if ok:
            v_items.append(("video", f"Suno Music Video MP4{fmt_size(sz)}", f"__file__|mp4|{res_u}", False, None, "mp4", 0)); break
    if not mp3_items and not v_items: return None
    return title, thumb, v_items, mp3_items, {"User-Agent": ua, "Referer": "https://suno.com/"}


def is_supported_media_url(url):
    try:
        from urllib.parse import urlparse
        u = str(url or "").strip()
        if not u.startswith(("http://", "https://")):
            return False, ""
        p = urlparse(u)
        host = (p.hostname or "").lower().strip(".")
        if not host or "." not in host:
            return False, ""
        path_low = (p.path or "").lower()
        if any(path_low.endswith(ext) for ext in DIRECT_MEDIA_EXTS):
            if path_low.endswith(".pdf"):
                return True, "PDF File"
            if path_low.endswith((".jpg", ".jpeg", ".png", ".webp", ".gif")):
                return True, "Photo"
            if path_low.endswith((".mp3", ".m4a", ".m4", ".m4b", ".m4r", ".aac", ".wav", ".ogg", ".opus", ".flac")):
                return True, "Audio"
            return True, "Direct Video"
        if _is_suno_url_v309(u) and (path_low not in ("", "/") or (p.query or "").strip()):
            return True, "Suno AI"
        _ck_lbl = _cloud_share_kind(u)
        if _ck_lbl and (path_low not in ("", "/") or (p.query or "").strip()):
            return True, _ck_lbl
        for dom, label in SUPPORTED_MEDIA_DOMAINS:
            if host == dom or host.endswith("." + dom):
                if path_low in ("", "/") and not (p.query or "").strip():
                    return False, ""
                return True, label
        return False, ""
    except Exception:
        return False, ""

def _install_safe_click_patch():
    try:
        from kivy.uix.button import Button as _Btn
        if getattr(_Btn, "_mytube_safe_click", False):
            return
        _Btn._mytube_safe_click = True
        _orig_init = _Btn.__init__
        _orig_down = _Btn.on_touch_down
        _orig_up = _Btn.on_touch_up

        def _safe_init(self, **kwargs):
            kwargs.setdefault("always_release", False)
            _orig_init(self, **kwargs)

        def _safe_down(self, touch):
            if self.collide_point(*touch.pos):
                touch.ud[f"_sc_pt_{id(self)}"] = (touch.x, touch.y)
            return _orig_down(self, touch)

        def _safe_up(self, touch):
            if touch.grab_current is self:
                pt = touch.ud.pop(f"_sc_pt_{id(self)}", None)
                moved = 0.0
                if pt is not None:
                    moved = ((touch.x - pt[0]) ** 2 + (touch.y - pt[1]) ** 2) ** 0.5
                now = time.monotonic()
                too_fast = (now - getattr(self, "_sc_last_ts", 0.0)) < 0.28
                if moved > dp(14) or (not self.collide_point(*touch.pos)) or too_fast:
                    touch.ungrab(self)
                    self.state = "normal"
                    return True
                self._sc_last_ts = now
            return _orig_up(self, touch)

        _Btn.__init__ = _safe_init
        _Btn.on_touch_down = _safe_down
        _Btn.on_touch_up = _safe_up

        # [MYTUBE_HOOK:PY_V163_ACCIDENTAL_TOUCH_GUARD]
        # [MYTUBE_HOOK:PY_V168_SCREENSHOT_MULTITOUCH_GUARD]
        import time as _mt_t, math as _mt_m, weakref as _mt_wr
        from kivy.metrics import dp as _mt_dp
        from kivy.core.window import Window as _mt_Win
        from kivy.base import EventLoop as _mt_Loop
        _mt_prev_down = _Btn.on_touch_down
        _mt_prev_move = _Btn.on_touch_move
        _mt_prev_up = _Btn.on_touch_up
        _mt_guard = {'last_rel': 0.0, 'block_until': 0.0, 'multi_until': 0.0, 'last_down': 0.0, 'epoch': 0}
        _mt_active = {}
        _mt_down_btns = _mt_wr.WeakSet()
        def _mt_prune_active(_now):
            for _k in [k for k, ts in list(_mt_active.items()) if (_now - ts) > 2.5]:
                _mt_active.pop(_k, None)
        def _mt_trip_multi(_now):
            _mt_guard['epoch'] += 1
            _mt_guard['multi_until'] = max(_mt_guard['multi_until'], _now + 1.0)
            try:
                for _t in list(getattr(_mt_Loop, 'touches', ())):
                    try:
                        _t.ud['_mt_cancel'] = True
                    except Exception:
                        pass
            except Exception:
                pass
            for _b in list(_mt_down_btns):
                try:
                    _b.state = 'normal'
                except Exception:
                    pass
            _mt_down_btns.clear()
        def _mt_bump_cd(*_a):
            _mt_guard['block_until'] = max(_mt_guard['block_until'], _mt_t.monotonic() + 0.45)
        def _mt_win_down(_w, touch):
            if getattr(touch, 'is_mouse_scrolling', False):
                return False
            _now = _mt_t.monotonic()
            _mt_prune_active(_now)
            _mt_active[touch.uid] = _now
            touch.ud['_mt_real_t0'] = _now
            _rapid = (_now - _mt_guard['last_down']) < 0.09
            _mt_guard['last_down'] = _now
            if len(_mt_active) >= 2 or len(getattr(_mt_Loop, 'touches', ())) >= 2 or _rapid:
                _mt_trip_multi(_now)
            return False
        def _mt_win_up(_w, touch):
            _mt_active.pop(touch.uid, None)
            return False
        def _mt_win_key(_w, key, *_a):
            if key in (24, 25, 1073741952, 1073741953):
                _mt_trip_multi(_mt_t.monotonic())
            return False
        try:
            _mt_Win.bind(on_focus=lambda _w, val: _mt_bump_cd() if val else None)
            _mt_Win.bind(on_touch_down=_mt_win_down, on_touch_up=_mt_win_up, on_key_down=_mt_win_key)
        except Exception:
            pass
        def _mt_spos(touch):
            try:
                return (float(touch.sx) * float(_mt_Win.width), float(touch.sy) * float(_mt_Win.height))
            except Exception:
                return (float(touch.x), float(touch.y))
        def _mt_guard_down(self, touch):
            if getattr(touch, 'is_mouse_scrolling', False):
                return _mt_prev_down(self, touch)
            if not self.collide_point(*touch.pos):
                return _mt_prev_down(self, touch)
            _now = _mt_t.monotonic()
            _mt_prune_active(_now)
            if _now < _mt_guard['block_until'] or _now < _mt_guard['multi_until']:
                return False
            if len(_mt_active) >= 2 or len(getattr(_mt_Loop, 'touches', ())) >= 2:
                _mt_trip_multi(_now)
                return False
            _sx, _sy = _mt_spos(touch)
            try:
                _edge = float(_mt_dp(10))
                if _mt_Win.width > _edge * 4 and (_sx < _edge or _sx > (_mt_Win.width - _edge)):
                    return False
            except Exception:
                pass
            touch.ud['_mt_spos'] = (_sx, _sy)
            touch.ud['_mt_maxd'] = 0.0
            touch.ud['_mt_cancel'] = False
            touch.ud['_mt_epoch'] = _mt_guard['epoch']
            touch.ud['_mt_t0'] = _now
            _res = _mt_prev_down(self, touch)
            if _res:
                try:
                    _mt_down_btns.add(self)
                except Exception:
                    pass
            return _res
        def _mt_guard_move(self, touch):
            if touch.grab_current is self or '_mt_spos' in touch.ud:
                _now = _mt_t.monotonic()
                _sx, _sy = _mt_spos(touch)
                _x0, _y0 = touch.ud.get('_mt_spos', (_sx, _sy))
                _d = _mt_m.hypot(_sx - _x0, _sy - _y0)
                if _d > touch.ud.get('_mt_maxd', 0.0):
                    touch.ud['_mt_maxd'] = _d
                _multi_hit = (_now < _mt_guard['multi_until']) or (touch.ud.get('_mt_epoch') != _mt_guard['epoch']) or (len(_mt_active) >= 2) or (len(getattr(_mt_Loop, 'touches', ())) >= 2)
                if _multi_hit or touch.ud.get('_mt_maxd', 0.0) > float(_mt_dp(16)) or (touch.grab_current is self and not self.collide_point(*touch.pos)):
                    touch.ud['_mt_cancel'] = True
                    if touch.grab_current is self:
                        try:
                            self.state = 'normal'
                            _mt_down_btns.discard(self)
                            touch.ungrab(self)
                        except Exception:
                            pass
                        return False
            return _mt_prev_move(self, touch)
        def _mt_guard_up(self, touch):
            if touch.grab_current is self:
                _now = _mt_t.monotonic()
                _mt_down_btns.discard(self)
                _mt_active.pop(touch.uid, None)
                _mt_prune_active(_now)
                _sx, _sy = _mt_spos(touch)
                _x0, _y0 = touch.ud.get('_mt_spos', (_sx, _sy))
                _d = _mt_m.hypot(_sx - _x0, _sy - _y0)
                _maxd = max(_d, touch.ud.get('_mt_maxd', 0.0))
                _slop = float(_mt_dp(16))
                _same_cd = (_now - float(getattr(self, '_mt_last_tap', 0.0))) < 0.28
                _glob_cd = (_now - _mt_guard['last_rel']) < 0.10
                _t0_real = touch.ud.get('_mt_real_t0', touch.ud.get('_mt_t0', _now))
                _too_fast = (_now - _t0_real) < 0.012
                _multi_hit = (_now < _mt_guard['multi_until']) or (touch.ud.get('_mt_epoch') != _mt_guard['epoch']) or (len(_mt_active) >= 1) or (len(getattr(_mt_Loop, 'touches', ())) > 1)
                if _multi_hit or _too_fast or touch.ud.get('_mt_cancel', False) or (not self.collide_point(*touch.pos)) or _maxd > _slop or _same_cd or _glob_cd or _now < _mt_guard['block_until']:
                    try:
                        self.state = 'normal'
                        touch.ungrab(self)
                    except Exception:
                        pass
                    return True
                self._mt_last_tap = _now
                _mt_guard['last_rel'] = _now
            return _mt_prev_up(self, touch)
        _Btn.on_touch_down = _mt_guard_down
        _Btn.on_touch_move = _mt_guard_move
        _Btn.on_touch_up = _mt_guard_up

    except Exception:
        pass

def extract_yt_thumb_fallback(url):
    try:
        u = str(url or "")
        m = re.search(r"(?:v=|youtu\.be/|/shorts/|/embed/)([A-Za-z0-9_-]{11})", u)
        if m:
            return f"https://i.ytimg.com/vi/{m.group(1)}/hqdefault.jpg"
    except Exception:
        pass
    return ""

def embed_mp3_cover(mp3_path, thumb_url):
    try:
        if not mp3_path or not os.path.isfile(mp3_path):
            return False
        if not mp3_path.lower().endswith(".mp3"):
            return False
        if not thumb_url or not str(thumb_url).startswith(("http://", "https://")):
            return False
        ffmpeg_bin, lib_dir = get_ffmpeg_bin()
        if not ffmpeg_bin:
            return False
        import urllib.request
        tmp_img = mp3_path + ".cover.jpg"
        tmp_out = mp3_path + ".art.mp3"
        try:
            req = urllib.request.Request(
                str(thumb_url),
                headers={"User-Agent": "Mozilla/5.0 (Linux; Android 14; Mobile) Chrome/126.0.0.0 Mobile Safari/537.36"},
            )
            with urllib.request.urlopen(req, timeout=12) as resp:
                img_bytes = resp.read(3 * 1024 * 1024)
            if not img_bytes or len(img_bytes) < 512:
                return False
            with open(tmp_img, "wb") as fp:
                fp.write(img_bytes)
            env = os.environ.copy()
            if lib_dir:
                env["LD_LIBRARY_PATH"] = f"{lib_dir}:{env.get('LD_LIBRARY_PATH', '')}".strip(":")
            cmd = [
                ffmpeg_bin, "-y", "-nostdin", "-loglevel", "error",
                "-i", mp3_path, "-i", tmp_img,
                "-map", "0:a", "-map", "1:v",
                "-c:a", "copy", "-c:v", "mjpeg",
                "-id3v2_version", "3",
                "-metadata:s:v", "title=Album cover",
                "-metadata:s:v", "comment=Cover (front)",
                tmp_out,
            ]
            res = subprocess.run(cmd, env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=45)
            if res.returncode == 0 and os.path.isfile(tmp_out) and os.path.getsize(tmp_out) > 1024:
                os.replace(tmp_out, mp3_path)
                return True
        finally:
            for tp in (tmp_img, tmp_out):
                try:
                    if os.path.exists(tp):
                        os.remove(tp)
                except Exception:
                    pass
    except Exception:
        pass
    return False

def auto_sort_mytube_file(file_path, kind="", thumb_url="", src_url="", embed_art=True):
    try:
        if not file_path or not os.path.isfile(file_path):
            return file_path
        ext = os.path.splitext(file_path)[1].lower()
        if kind == "audio" or ext in (".mp3", ".m4a", ".opus", ".aac", ".wav", ".flac"):
            sub = "MP3"
        elif ext == ".pdf":
            sub = "PDF"
        elif ext in (".jpg", ".jpeg", ".png", ".webp", ".gif"):
            sub = "Photos"
        else:
            sub = "Video"

        if embed_art and sub == "MP3" and ext == ".mp3":
            th = thumb_url or extract_yt_thumb_fallback(src_url)
            if th:
                embed_mp3_cover(file_path, th)

        base_root = "/sdcard/Download/MyTube"
        target_dir = os.path.join(base_root, sub)
        if os.path.abspath(os.path.dirname(file_path)) == os.path.abspath(target_dir):
            return file_path

        os.makedirs(target_dir, exist_ok=True)
        fname = os.path.basename(file_path)
        stem, fext = os.path.splitext(fname)
        dest = os.path.join(target_dir, fname)
        n = 1
        while os.path.exists(dest):
            dest = os.path.join(target_dir, f"{stem}_{n}{fext}")
            n += 1

        old_path = file_path
        try:
            os.replace(old_path, dest)
        except Exception:
            import shutil
            shutil.move(old_path, dest)

        try:
            _MSC = autoclass("android.media.MediaScannerConnection")
            _PA = autoclass("org.kivy.android.PythonActivity")
            if _PA.mActivity:
                _MSC.scanFile(_PA.mActivity, [old_path, dest], None, None)
        except Exception:
            pass
        return dest
    except Exception:
        return file_path


def _mp4_has_moov_atom(path):
    try:
        if not path or not os.path.exists(path):
            return False
        sz = os.path.getsize(path)
        if sz < 256:
            return False
        with open(path, "rb") as f:
            pos = 0
            for _ in range(64):
                if pos + 8 > sz:
                    break
                f.seek(pos)
                hdr = f.read(16)
                if len(hdr) < 8:
                    break
                bsz = int.from_bytes(hdr[:4], "big")
                btype = hdr[4:8]
                if bsz == 1 and len(hdr) >= 16:
                    bsz = int.from_bytes(hdr[8:16], "big")
                elif bsz == 0:
                    bsz = sz - pos
                if btype == b"moov" and bsz >= 32 and (pos + bsz) <= sz:
                    return True
                if bsz < 8:
                    break
                pos += bsz
    except Exception:
        return False
    return False

def _atomic_move_media_v225(src_path, dest_path):
    tmp_dest = dest_path + ".mytube_part"
    try:
        if os.path.exists(tmp_dest):
            os.remove(tmp_dest)
    except Exception:
        pass
    try:
        shutil.move(src_path, tmp_dest)
        os.replace(tmp_dest, dest_path)
    except Exception:
        try:
            if os.path.exists(tmp_dest):
                os.remove(tmp_dest)
        except Exception:
            pass
        raise
    try:
        if ANDROID_READY and PythonActivity.mActivity is not None:
            MSC = autoclass("android.media.MediaScannerConnection")
            MSC.scanFile(PythonActivity.mActivity.getApplicationContext(), [dest_path], None, None)
    except Exception:
        pass

def run_ffmpeg_cmd(cmd_args, check_cancel_fn, log_path):
    ffmpeg_bin, lib_dir = get_ffmpeg_bin()
    if not ffmpeg_bin: return False, "FFmpeg binary not found"
    env = os.environ.copy()
    if lib_dir:
        old_ld = env.get("LD_LIBRARY_PATH", "")
        env["LD_LIBRARY_PATH"] = f"{lib_dir}:{old_ld}" if old_ld else lib_dir
    try:
        with open(log_path, "wb") as lf:
            proc = subprocess.Popen([ffmpeg_bin, "-nostdin", "-loglevel", "error"] + cmd_args, stdout=subprocess.DEVNULL, stderr=lf, env=env)
            while proc.poll() is None:
                if check_cancel_fn():
                    try: proc.kill()
                    except Exception: pass
                    raise DownloadCancelled()
                time.sleep(0.2)
        err_txt = ""
        try:
            if os.path.exists(log_path):
                raw = open(log_path, "r", encoding="utf-8", errors="ignore").read().strip()
                err_txt = re.sub(r"/data/app/[^\s\"]+/lib/arm64/", "", raw)[-160:]
                os.remove(log_path)
        except Exception: pass
        return (proc.returncode == 0), err_txt
    except DownloadCancelled: raise
    except Exception as e: return False, str(e)[:120]


def guess_mime(filename, is_audio=False):
    ext = os.path.splitext(filename)[1].lower()
    if ext == ".mp3": return "audio/mpeg"
    if ext == ".m4a": return "audio/mp4"
    if ext == ".mp4": return "video/mp4"
    if ext == ".webm": return "audio/webm" if is_audio else "video/webm"
    return "audio/mpeg" if is_audio else "video/mp4"


def save_to_public_downloads(src_path, filename, is_audio=False):
    _ext_s = os.path.splitext(str(filename or ''))[1].lower()
    _mt_sub = 'MP3' if _ext_s in ('.mp3', '.m4a', '.opus', '.aac', '.wav', '.flac') else ('PDF' if _ext_s == '.pdf' else ('Photos' if _ext_s in ('.jpg', '.jpeg', '.png', '.webp', '.gif') else 'Video'))
    if not os.path.exists(src_path): return None, None, None
    mime_type = guess_mime(filename, is_audio=is_audio)
    if ANDROID_READY and BuildVersion.SDK_INT >= 29 and MediaStoreDownloads is not None:
        try:
            ctx = get_app_context()
            resolver = ctx.getContentResolver()
            values = ContentValues()
            values.put("_display_name", str(filename))
            values.put("mime_type", str(mime_type))
            values.put("relative_path", f"Download/MyTube/{_mt_sub}")
            used_pending = False
            try:
                if JInteger is not None: values.put("is_pending", JInteger(1)); used_pending = True
            except Exception: used_pending = False
            uri = resolver.insert(MediaStoreDownloads.EXTERNAL_CONTENT_URI, values)
            if uri is not None:
                out_stream = resolver.openOutputStream(uri)
                if out_stream is not None:
                    try:
                        copied = False
                        if FileUtils is not None:
                            try:
                                fis = FileInputStream(src_path)
                                try: FileUtils.copy(fis, out_stream); copied = True
                                finally: fis.close()
                            except Exception: copied = False
                        if not copied:
                            with open(src_path, "rb") as f:
                                while True:
                                    chunk = f.read(65536)
                                    if not chunk: break
                                    out_stream.write(chunk)
                        out_stream.flush()
                    finally: out_stream.close()
                    if used_pending:
                        try:
                            done_vals = ContentValues(); done_vals.put("is_pending", JInteger(0))
                            resolver.update(uri, done_vals, None, None)
                        except Exception: pass
                    try: os.remove(src_path)
                    except Exception: pass
                    return f"Downloads/MyTube/{filename}", str(uri.toString()), mime_type
        except Exception: pass

    try:
        target_dir = f"/storage/emulated/0/Download/MyTube/{_mt_sub}"
        os.makedirs(target_dir, exist_ok=True)
        dst = os.path.join(target_dir, filename)
        shutil.copy2(src_path, dst)
        try: os.remove(src_path)
        except Exception: pass
        if ANDROID_READY and MediaScannerConnection is not None:
            try:
                ctx = get_app_context()
                if ctx: MediaScannerConnection.scanFile(ctx, [dst], [mime_type], None)
            except Exception: pass
        return f"Downloads/MyTube/{filename}", None, mime_type
    except Exception:
        return src_path, None, mime_type


def open_downloaded_media(content_uri_str, mime_type):
    if not ANDROID_READY or not content_uri_str: return False
    try:
        ctx = get_app_context()
        if ctx and DownloadServiceCls is not None:
            return bool(DownloadServiceCls.openMedia(ctx, str(content_uri_str), str(mime_type or "video/mp4")))
    except Exception: pass
    return False


def show_done_notification(title, text, media_uri, media_mime, notif_id):
    if not ANDROID_READY: return
    try:
        ctx = get_app_context()
        if ctx and DownloadServiceCls is not None:
            DownloadServiceCls.notifyComplete(ctx, str(title), str(text), str(media_uri or ""), str(media_mime or ""), int(notif_id))
    except Exception: pass


import concurrent.futures as _cf_v26
import http.client as _hc_v26
import ssl as _ssl_v26
import urllib.parse as _up_v26
import urllib.request as _ur_v26


def _make_tls_ctx_v26():
    try:
        import certifi
        return _ssl_v26.create_default_context(cafile=certifi.where())
    except Exception:
        return _ssl_v26.create_default_context()


def _fmt_speed_v26(bps):
    if not bps or bps <= 0:
        return ""
    if bps >= 1048576:
        return f"{bps / 1048576.0:.1f} MB/s"
    return f"{bps / 1024.0:.0f} KB/s"


def _turbo_range_dl_v26(
    stream_url,
    hdrs,
    out_path,
    check_ctrl=None,
    on_prog=None,
    max_conns=16,
    timeout=20,
    reject_html=False,
    resume_key=None,
):
    if not stream_url or not str(stream_url).startswith(("https://", "http://")):
        return False
    u_low = str(stream_url).lower()
    if ".m3u8" in u_low or "/manifest/" in u_low or "playlist.m3u8" in u_low:
        return False

    ctx = _make_tls_ctx_v26()
    base_h = {}
    for k, v in dict(hdrs or {}).items():
        if k and v and k.lower() not in ("range", "host", "content-length", "accept-encoding", "connection"):
            base_h[k] = str(v)
    base_h.setdefault("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
    base_h["Accept-Encoding"] = "identity"
    base_h["Connection"] = "keep-alive"

    final_url = str(stream_url)
    total = 0
    supports_range = False
    try:
        if check_ctrl:
            check_ctrl()
        ph = dict(base_h)
        ph["Range"] = "bytes=0-1023"
        req = _ur_v26.Request(final_url, headers=ph)
        with _ur_v26.urlopen(req, timeout=min(10, timeout), context=ctx) as pr:
            final_url = str(pr.geturl() or final_url)
            ct = str(pr.headers.get("Content-Type") or "").lower()
            if reject_html and ct.startswith("text/html"):
                raise RuntimeError("Direct file nahi mili — Browser mein play ya login karke Download dabao")
            if "mpegurl" in ct or "dash+xml" in ct:
                return False
            code = int(getattr(pr, "status", 200) or 200)
            cr = str(pr.headers.get("Content-Range") or "")
            if code == 206 and "/" in cr:
                ts = cr.rsplit("/", 1)[-1].strip()
                if ts.isdigit():
                    total = int(ts)
                    supports_range = total > 0
    except Exception as ex_p:
        if reject_html and "Direct file nahi mili" in str(ex_p):
            raise
        if "cancel" in str(ex_p).lower() or type(ex_p).__name__ == "DownloadCancelled":
            raise
        return False

    if not supports_range or total < 262144:
        return False

    is_gv_v307 = ("googlevideo.com" in u_low)
    if total <= 4 * 1024 * 1024:
        c_sz = 524288; eff_conns = min(max_conns, 8)
    elif total <= 20 * 1024 * 1024:
        c_sz = 1048576; eff_conns = min(max_conns, 10 if is_gv_v307 else 12)
    else:
        c_sz = 2097152; eff_conns = min(12 if is_gv_v307 else 16, max(8, int(max_conns)))

    all_chunks_v309 = []
    pos = 0
    while pos < total:
        end = min(total - 1, pos + c_sz - 1)
        all_chunks_v309.append((pos, end)); pos = end + 1

    use_disk_resume_v309 = bool(resume_key) and total >= (2 * 1024 * 1024)
    work_path_v309, meta_path_v309, done_set_v309, resumed_bytes_v309 = out_path, "", set(), 0
    if use_disk_resume_v309:
        rc_dir = _mt_resume_cache_dir_v309(out_path)
        if rc_dir:
            _mt_prune_resume_cache_v309(rc_dir)
            r_id = _hl_v309.sha1(f"{resume_key}|{total}|{c_sz}".encode("utf-8", "ignore")).hexdigest()[:20]
            work_path_v309 = os.path.join(rc_dir, f"{r_id}.mtpart")
            meta_path_v309 = work_path_v309 + ".json"
            try:
                if os.path.exists(work_path_v309) and os.path.getsize(work_path_v309) == total and os.path.exists(meta_path_v309):
                    with open(meta_path_v309, "r", encoding="utf-8") as mf: md = json.load(mf)
                    if int(md.get("total") or 0) == total and int(md.get("c_sz") or 0) == c_sz:
                        for ci in md.get("done") or []:
                            ci_i = int(ci)
                            if 0 <= ci_i < len(all_chunks_v309): done_set_v309.add(ci_i)
            except Exception: done_set_v309.clear()
        else: use_disk_resume_v309 = False

    if not done_set_v309:
        try:
            with open(work_path_v309, "wb") as pf: pf.truncate(total)
        except Exception: return False
    else:
        for ci_i in done_set_v309:
            s_i, e_i = all_chunks_v309[ci_i]; resumed_bytes_v309 += (e_i - s_i + 1)

    chunks = [(ci_i, s_i, e_i) for ci_i, (s_i, e_i) in enumerate(all_chunks_v309) if ci_i not in done_set_v309]
    workers = max(1, min(int(eff_conns), len(chunks))) if chunks else 1
    parsed = _up_v26.urlsplit(final_url)
    scheme = (parsed.scheme or "https").lower()
    host = parsed.hostname or ""
    port = parsed.port or (443 if scheme == "https" else 80)
    req_target = (parsed.path or "/") + (("?" + parsed.query) if parsed.query else "")

    q_lock, q_idx, done_lock, meta_lock_v309 = threading.Lock(), [0], threading.Lock(), threading.Lock()
    got_total, abort_ev, t0, last_emit, win_hist = [resumed_bytes_v309], threading.Event(), time.monotonic(), [0.0], [(time.monotonic(), resumed_bytes_v309)]

    def _save_chunk_meta_v309(c_idx):
        if not use_disk_resume_v309 or not meta_path_v309: return
        with meta_lock_v309:
            done_set_v309.add(c_idx)
            tmp_m = meta_path_v309 + ".tmp"
            try:
                with open(tmp_m, "w", encoding="utf-8") as mf:
                    json.dump({"total": total, "c_sz": c_sz, "done": sorted(done_set_v309), "ts": int(time.time())}, mf)
                os.replace(tmp_m, meta_path_v309)
            except Exception:
                try:
                    if os.path.exists(tmp_m): os.remove(tmp_m)
                except Exception: pass

    def _emit_now(force=False):
        now = time.monotonic()
        if not force and (now - last_emit[0]) < 0.30:
            return
        last_emit[0] = now
        with done_lock:
            g = got_total[0]
            win_hist.append((now, g))
            while len(win_hist) > 2 and (now - win_hist[0][0]) > 2.2:
                win_hist.pop(0)
            dt = max(0.18, now - win_hist[0][0])
            spd = max(0.0, (g - win_hist[0][1]) / dt)
        if on_prog:
            try:
                on_prog(g, total, spd)
            except Exception:
                pass

    def _open_conn():
        if scheme == "https":
            return _hc_v26.HTTPSConnection(host, port, timeout=timeout, context=ctx)
        return _hc_v26.HTTPConnection(host, port, timeout=timeout)

    def _close_conn(cn):
        if cn is not None:
            try:
                cn.close()
            except Exception:
                pass

    def _worker():
        conn = None
        fout = None
        try:
            fout = open(work_path_v309, "r+b", buffering=0)
            while not abort_ev.is_set():
                if check_ctrl:
                    try: check_ctrl()
                    except Exception: abort_ev.set(); raise
                with q_lock:
                    if q_idx[0] >= len(chunks): return True
                    c_idx_v309, s_b, e_b = chunks[q_idx[0]]; q_idx[0] += 1

                exp_len = e_b - s_b + 1
                chunk_done = 0
                ok_chunk = False
                for attempt in range(6):
                    if abort_ev.is_set():
                        return False
                    cur_start = s_b + chunk_done
                    rem_len = e_b - cur_start + 1
                    if rem_len <= 0:
                        ok_chunk = True
                        break
                    try:
                        if check_ctrl:
                            check_ctrl()
                        ch_h = dict(base_h)
                        ch_h["Range"] = f"bytes={cur_start}-{e_b}"

                        use_urllib = (attempt >= 3) or (not host)
                        if not use_urllib:
                            if conn is None:
                                conn = _open_conn()
                            conn.request("GET", req_target, headers=ch_h)
                            resp = conn.getresponse()
                            st_c = int(resp.status or 0)
                            if st_c in (301, 302, 303, 307, 308):
                                try: resp.read()
                                except Exception: pass
                                _close_conn(conn); conn = None
                                use_urllib = True
                            elif st_c in (403, 404, 410, 416):
                                try: resp.read()
                                except Exception: pass
                                _close_conn(conn); conn = None
                                abort_ev.set()
                                return False
                            elif st_c != 206 and not (st_c == 200 and cur_start == 0):
                                try: resp.read()
                                except Exception: pass
                                _close_conn(conn); conn = None
                                raise RuntimeError(f"HTTP {st_c}")
                            else:
                                fout.seek(cur_start)
                                att_got = 0
                                while att_got < rem_len:
                                    if abort_ev.is_set():
                                        _close_conn(conn); conn = None
                                        return False
                                    if check_ctrl:
                                        check_ctrl()
                                    need = min(524288, rem_len - att_got)
                                    buf = resp.read(need)
                                    if not buf:
                                        break
                                    fout.write(buf)
                                    n_b = len(buf)
                                    att_got += n_b
                                    chunk_done += n_b
                                    with done_lock:
                                        got_total[0] += n_b
                                    _emit_now(False)
                                if att_got != rem_len or str(resp.getheader("Connection") or "").lower() == "close":
                                    _close_conn(conn); conn = None

                        if use_urllib:
                            cur_start = s_b + chunk_done
                            rem_len = e_b - cur_start + 1
                            ch_h["Range"] = f"bytes={cur_start}-{e_b}"
                            req_c = _ur_v26.Request(final_url, headers=ch_h)
                            with _ur_v26.urlopen(req_c, timeout=timeout, context=ctx) as rc:
                                st_c = int(getattr(rc, "status", 200) or 200)
                                if st_c in (403, 404, 410, 416):
                                    abort_ev.set()
                                    return False
                                if st_c != 206 and not (st_c == 200 and cur_start == 0):
                                    raise RuntimeError(f"HTTP {st_c}")
                                fout.seek(cur_start)
                                att_got = 0
                                while att_got < rem_len:
                                    if abort_ev.is_set():
                                        return False
                                    if check_ctrl:
                                        check_ctrl()
                                    need = min(524288, rem_len - att_got)
                                    buf = rc.read(need)
                                    if not buf:
                                        break
                                    fout.write(buf)
                                    n_b = len(buf)
                                    att_got += n_b
                                    chunk_done += n_b
                                    with done_lock:
                                        got_total[0] += n_b
                                    _emit_now(False)

                        if chunk_done >= exp_len:
                            _save_chunk_meta_v309(c_idx_v309)
                            ok_chunk = True
                            break
                    except Exception as ex:
                        _close_conn(conn); conn = None
                        if "cancel" in str(ex).lower() or type(ex).__name__ == "DownloadCancelled":
                            abort_ev.set()
                            raise
                        if attempt == 5:
                            abort_ev.set()
                            return False
                        time.sleep(0.18 * (attempt + 1))
                if not ok_chunk:
                    abort_ev.set()
                    return False
            return False
        finally:
            _close_conn(conn)
            if fout is not None:
                try: fout.close()
                except Exception: pass

    if resumed_bytes_v309 > 0: _emit_now(True)
    try:
        if chunks:
            with _cf_v26.ThreadPoolExecutor(max_workers=workers) as ex:
                results = [f.result() for f in [ex.submit(_worker) for _ in range(workers)]]
        else: results = [True]
        if all(results) and not abort_ev.is_set() and os.path.exists(work_path_v309) and os.path.getsize(work_path_v309) == total:
            if work_path_v309 != out_path:
                try: os.replace(work_path_v309, out_path)
                except Exception: _shutil_v309.move(work_path_v309, out_path)
            if meta_path_v309 and os.path.exists(meta_path_v309):
                try: os.remove(meta_path_v309)
                except Exception: pass
            _emit_now(True); return True
    except Exception as ex_all:
        abort_ev.set()
        if "cancel" in str(ex_all).lower() or type(ex_all).__name__ == "DownloadCancelled":
            for _cp in (out_path, work_path_v309, meta_path_v309):
                if _cp and os.path.exists(_cp):
                    try: os.remove(_cp)
                    except Exception: pass
            raise
    if check_ctrl: check_ctrl()
    if not use_disk_resume_v309 and os.path.exists(out_path):
        try: os.remove(out_path)
        except Exception: pass
    return False


def _collect_ydl_cookies_hdr_v307(ydl_obj, target_url):
    try:
        p = _up_v26.urlsplit(str(target_url or ""))
        host = (p.hostname or "").lower()
        if not host:
            return ""
        pairs = []
        seen = set()
        cj = getattr(ydl_obj, "cookiejar", None)
        if cj is not None:
            for ck in cj:
                dom = str(getattr(ck, "domain", "") or "").lstrip(".").lower()
                nm = str(getattr(ck, "name", "") or "").strip()
                val = str(getattr(ck, "value", "") or "").strip()
                if not nm or not val or nm in seen:
                    continue
                if dom and (host == dom or host.endswith("." + dom)):
                    seen.add(nm)
                    pairs.append(f"{nm}={val}")
        return "; ".join(pairs)
    except Exception:
        return ""

def _ytdl_turbo_single_v26(yt_dlp_mod, opts, url, out_prefix, check_ctrl=None, on_prog=None, max_conns=16, resume_key=None):
    info = {}
    try:
        m_opts = dict(opts)
        m_opts["progress_hooks"] = []
        ck_hdr_jar = ""
        with yt_dlp_mod.YoutubeDL(m_opts) as ydl_m:
            info = ydl_m.extract_info(url, download=False) or {}
            s_cand = info.get("url")
            if s_cand:
                ck_hdr_jar = _collect_ydl_cookies_hdr_v307(ydl_m, s_cand)
        if info.get("requested_formats"):
            return None, info
        s_url = info.get("url")
        if not s_url:
            return None, info
        proto = str(info.get("protocol") or "").lower()
        if "m3u8" in proto or "dash" in proto:
            return None, info
        ext = str(info.get("ext") or "mp4").strip().lstrip(".") or "mp4"
        hdrs = dict(opts.get("http_headers") or {})
        hdrs.update(dict(info.get("http_headers") or {}))
        has_ck = any(str(k).lower() == "cookie" and v for k, v in hdrs.items())
        if not has_ck:
            if ck_hdr_jar:
                hdrs["Cookie"] = ck_hdr_jar
            elif str(info.get("cookies") or "").strip():
                hdrs["Cookie"] = str(info.get("cookies")).strip()
        dst = f"{out_prefix}.{ext}"
        rk_eff = resume_key or f"ytdl|{url}|{opts.get('format') or ''}|{ext}"
        ok = _turbo_range_dl_v26(s_url, hdrs, dst, check_ctrl=check_ctrl, on_prog=on_prog, max_conns=max_conns, resume_key=rk_eff)
        if ok and os.path.exists(dst) and os.path.getsize(dst) > 1024:
            return dst, info
    except Exception as ex:
        if "cancel" in str(ex).lower() or type(ex).__name__ == "DownloadCancelled":
            raise
    return None, info


def notify_job_progress(job_id, title, text, progress=-1):
    if not ANDROID_READY: return
    try:
        ctx = get_app_context()
        if ctx and DownloadServiceCls is not None:
            DownloadServiceCls.notifyJobProgress(ctx, int(job_id), str(title), str(text), int(progress))
    except Exception: pass


def cancel_job_notif(job_id):
    if not ANDROID_READY: return
    try:
        ctx = get_app_context()
        if ctx and DownloadServiceCls is not None: DownloadServiceCls.cancelJobNotif(ctx, int(job_id))
    except Exception: pass


def update_fg_download_notification(title, text, progress=0, show_stop=True):
    if not ANDROID_READY: return
    try:
        ctx = get_app_context()
        if ctx:
            svc_intent = Intent()
            svc_intent.setClassName(ctx.getPackageName(), "com.clipflowapps.clipflowsaver.DownloadKeepAliveService")
            svc_intent.setAction("com.clipflowapps.clipflowsaver.DL_UPDATE")
            svc_intent.putExtra("title", JString(str(title)))
            svc_intent.putExtra("text", JString(str(text)))
            svc_intent.putExtra("progress", int(progress))
            svc_intent.putExtra("show_stop", bool(show_stop))
            if BuildVersion.SDK_INT >= 26:
                try:
                    ctx.startForegroundService(svc_intent)
                except Exception:
                    try: ctx.startService(svc_intent)
                    except Exception: pass
            else: ctx.startService(svc_intent)
    except Exception: pass


def stop_fg_download_service():
    if not ANDROID_READY: return
    try:
        ctx = get_app_context()
        if ctx:
            svc_intent = Intent()
            svc_intent.setClassName(ctx.getPackageName(), "com.clipflowapps.clipflowsaver.DownloadKeepAliveService")
            ctx.stopService(svc_intent)
    except Exception: pass
    cancel_notification(101)


def cancel_notification(notif_id=101):
    if not ANDROID_READY: return
    try:
        ctx = get_app_context()
        if ctx: cast(NotificationManager, ctx.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(notif_id)
    except Exception: pass


def extract_url_from_intent(intent, mActivity=None):
    if not intent: return None
    texts = []
    try:
        s = intent.getStringExtra(Intent.EXTRA_TEXT)
        if s: texts.append(str(s))
    except Exception: pass
    try:
        cs = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
        if cs is not None: texts.append(str(cs.toString()))
    except Exception: pass
    try:
        clip = intent.getClipData()
        if clip is not None:
            for i in range(clip.getItemCount()):
                item = clip.getItemAt(i)
                if item is not None:
                    t = item.getText()
                    if t is not None: texts.append(str(t.toString()))
                    elif mActivity is not None:
                        ct = item.coerceToText(mActivity)
                        ct = _clean_clip_v89(ct.toString() if hasattr(ct, "toString") else ct)
                        if ct: texts.append(str(ct))
    except Exception: pass
    try:
        ds = intent.getDataString()
        if ds: texts.append(str(ds))
    except Exception: pass
    for raw in texts:
        m = re.search(r"https?://[^\s<>\"']+", raw.strip())
        if m:
            u = m.group(0)
            return ("https://" + u[7:]) if u.startswith("http://") else u
    return None


def merge_video_audio_fallback(video_path, audio_path, output_path, check_cancel_fn, is_webm=False):
    v_ext = MediaExtractor(); a_ext = MediaExtractor(); muxer = None
    try:
        v_ext.setDataSource(video_path); a_ext.setDataSource(audio_path)
        muxer = MediaMuxer(output_path, OutputFormat.MUXER_OUTPUT_WEBM if is_webm else OutputFormat.MUXER_OUTPUT_MPEG_4)
        v_track = -1
        for i in range(v_ext.getTrackCount()):
            fmt = v_ext.getTrackFormat(i); mime = str(fmt.getString(MediaFormat.KEY_MIME) or "")
            if mime.startswith("video/"):
                if (not is_webm) and (not any(k in mime for k in ("avc", "hevc", "mp4v", "av01"))): return False
                v_ext.selectTrack(i); v_track = muxer.addTrack(fmt); break
        a_track = -1
        for i in range(a_ext.getTrackCount()):
            fmt = a_ext.getTrackFormat(i); mime = str(fmt.getString(MediaFormat.KEY_MIME) or "")
            if mime.startswith("audio/"):
                if (not is_webm) and ("mp4a" not in mime): return False
                a_ext.selectTrack(i); a_track = muxer.addTrack(fmt); break
        if v_track < 0 or a_track < 0: return False
        muxer.start()
        buf = ByteBuffer.allocate(2 * 1024 * 1024); info = BufferInfo()
        for ext_obj, trk in ((v_ext, v_track), (a_ext, a_track)):
            step, last_pts = 0, -1
            while True:
                if step % 200 == 0 and check_cancel_fn(): raise DownloadCancelled()
                step += 1; buf.clear()
                size = ext_obj.readSampleData(buf, 0)
                if size < 0: break
                pts = max(0, int(ext_obj.getSampleTime()))
                if pts < last_pts: pts = last_pts
                last_pts = pts
                info.set(0, int(size), pts, 1 if (int(ext_obj.getSampleFlags()) & 1) else 0)
                muxer.writeSampleData(trk, buf, info)
                if not ext_obj.advance(): break
        muxer.stop()
        return os.path.exists(output_path) and os.path.getsize(output_path) > 1000
    except DownloadCancelled: raise
    except Exception: return False
    finally:
        for obj in (muxer, v_ext, a_ext):
            try:
                if obj: obj.release()
            except Exception: pass


def download_direct_http(url, dst_path, headers, check_cancel_fn, on_progress):
    if not str(url).startswith("https://"): raise RuntimeError("Sirf secure HTTPS links allowed hain")
    hdrs = {"User-Agent": "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36"}
    if isinstance(headers, dict):
        for k, v in headers.items():
            if k and v: hdrs[str(k)] = str(v)
    req = urllib.request.Request(url, headers=hdrs, method="GET")
    with urllib.request.urlopen(req, timeout=25, context=build_strict_ssl_context()) as resp:
        cl = resp.headers.get("Content-Length")
        total = int(cl) if (cl and cl.isdigit()) else 0
        dl = 0
        with open(dst_path, "wb") as out:
            while True:
                check_cancel_fn()
                chunk = resp.read(65536)
                if not chunk: break
                out.write(chunk); dl += len(chunk); on_progress(dl, total)


def res_label(h):
    if h >= 4320: return f"8K ({h}p)"
    if h >= 2160: return f"4K ({h}p)"
    if h >= 1440: return f"2K ({h}p)"
    if h >= 1080: return f"{h}p Full HD"
    if h >= 720: return f"{h}p HD"
    return f"{h}p"


def safe_filename(name):
    return re.sub(r'[\\/*?:"<>|\r\n]+', "", str(name or "")).strip()[:60] or "MyTube_Media"


def fmt_size(num_bytes):
    if not num_bytes or num_bytes <= 0: return ""
    mb = num_bytes / (1024.0 * 1024.0)
    if mb >= 1.0: return f" (~{mb:.1f} MB)"
    kb = num_bytes / 1024.0
    return f" (~{kb:.0f} KB)" if kb >= 1.0 else ""


def probe_url_size(url, headers=None):
    if not url or not str(url).startswith("https://"): return 0
    u = str(url)
    if ".m3u8" in u or ".mpd" in u: return 0
    m = re.search(r"[?&]clen=(\d+)", u)
    if m and int(m.group(1)) > 0: return int(m.group(1))
    hdrs = {"User-Agent": "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36"}
    if isinstance(headers, dict):
        for k, v in headers.items():
            if k and v: hdrs[str(k)] = str(v)
    ctx = build_strict_ssl_context()
    try:
        with urllib.request.urlopen(urllib.request.Request(u, headers=hdrs, method="HEAD"), timeout=2.5, context=ctx) as resp:
            cl = resp.headers.get("Content-Length")
            if cl and cl.isdigit() and int(cl) > 0: return int(cl)
    except Exception: pass
    try:
        r_hdrs = dict(hdrs); r_hdrs["Range"] = "bytes=0-0"
        with urllib.request.urlopen(urllib.request.Request(u, headers=r_hdrs, method="GET"), timeout=2.5, context=ctx) as resp:
            m_cr = re.search(r"/(\d+)$", (resp.headers.get("Content-Range") or "").strip())
            if m_cr and int(m_cr.group(1)) > 0: return int(m_cr.group(1))
            cl = resp.headers.get("Content-Length")
            if cl and cl.isdigit() and int(cl) > 1: return int(cl)
    except Exception: pass
    return 0


def parse_formats(formats, duration=0, info_headers=None, info_obj=None):
    if (not formats) and isinstance(info_obj, dict) and info_obj.get("url"):
        formats = [{
            "format_id": str(info_obj.get("format_id") or "best"),
            "ext": str(info_obj.get("ext") or "mp4"),
            "url": info_obj.get("url"),
            "height": info_obj.get("height"), "width": info_obj.get("width"),
            "vcodec": info_obj.get("vcodec") or "h264", "acodec": info_obj.get("acodec") or "aac",
            "filesize": info_obj.get("filesize") or info_obj.get("filesize_approx") or 0,
            "http_headers": info_obj.get("http_headers") or info_headers,
        }]

    best_m4a_id, best_m4a_abr = None, -1
    best_webm_id, best_webm_abr = None, -1
    best_any_audio_id, best_any_audio_abr = None, -1
    fallback_combined_id = None
    fmt_by_id = {}

    for f in formats:
        ext = str(f.get("ext") or "").lower(); fid = f.get("format_id")
        if not fid or ext == "mhtml": continue
        fmt_by_id[fid] = f
        raw_v, raw_a, height = f.get("vcodec"), f.get("acodec"), f.get("height")
        is_video = (raw_v is not None and raw_v != "none") or (raw_v is None and bool(height))
        is_audio = (raw_a is not None and raw_a != "none")
        abr = f.get("abr") or f.get("tbr") or 0
        if is_video and is_audio and not fallback_combined_id: fallback_combined_id = fid
        if (not is_video) and is_audio:
            if abr > best_any_audio_abr: best_any_audio_abr, best_any_audio_id = abr, fid
            if ext == "m4a" and abr > best_m4a_abr: best_m4a_abr, best_m4a_id = abr, fid
            elif ext == "webm" and abr > best_webm_abr: best_webm_abr, best_webm_id = abr, fid

    video_by_h = {}
    for f in formats:
        fid = f.get("format_id"); ext = str(f.get("ext") or "").lower()
        if not fid or ext == "mhtml": continue
        raw_v, raw_a, height, width = f.get("vcodec"), f.get("acodec"), f.get("height"), f.get("width")
        size = f.get("filesize") or f.get("filesize_approx") or 0
        is_video = (raw_v is not None and raw_v != "none") or (raw_v is None and bool(height))
        is_audio = (raw_a is not None and raw_a != "none")
        if is_video and height:
            q = min(width, height) if (width and height) else height
            if q < 360: continue
            if (not is_audio) and str(raw_a or "").lower() == "none" and (not best_any_audio_id) and fallback_combined_id:
                continue
            is_mp4 = (ext == "mp4"); is_avc = "avc" in str(raw_v or "").lower()
            score = (2 if is_audio else 1, 2 if is_mp4 else 0, 1 if is_avc else 0, size)
            prev = video_by_h.get(q)
            if not prev or score > prev[0]:
                if is_audio: needs_merge, a_id, v_ext = False, None, ext
                elif is_mp4 and (best_m4a_id or best_any_audio_id): needs_merge, a_id, v_ext = True, (best_m4a_id or best_any_audio_id), "mp4"
                elif ext == "webm" and (best_webm_id or best_any_audio_id): needs_merge, a_id, v_ext = True, (best_webm_id or best_any_audio_id), "webm"
                elif best_any_audio_id: needs_merge, a_id, v_ext = True, best_any_audio_id, "mp4"
                else: needs_merge, a_id, v_ext = False, None, ext
                video_by_h[q] = (score, q, fid, needs_merge, a_id, v_ext)

    fallback_generic_videos = []
    if not video_by_h:
        for f in formats:
            fid = f.get("format_id"); ext = str(f.get("ext") or "mp4").lower()
            if not fid or ext == "mhtml" or f.get("vcodec") == "none": continue
            out_ext = "mp4" if ext in ("m3u8", "ts", "unknown_video", "") else ext
            fallback_generic_videos.append((f.get("height") or 0, fid, out_ext))
            if not fallback_combined_id: fallback_combined_id = fid

    mp3_src_id = best_m4a_id or best_any_audio_id or fallback_combined_id
    if not mp3_src_id and video_by_h:
        for _, _, _vfid, _nm, _aid, _ in sorted(video_by_h.values(), key=lambda x: x[1], reverse=True):
            _fo = fmt_by_id.get(_vfid) or {}
            if str(_fo.get("acodec") or "").lower() != "none":
                mp3_src_id = _vfid
                break
    if not mp3_src_id and fallback_generic_videos:
        mp3_src_id = max(fallback_generic_videos, key=lambda x: x[0])[1]
    dur = float(duration or 0)
    if dur <= 0:
        for f in formats:
            if f.get("duration") and float(f.get("duration")) > 0: dur = float(f.get("duration")); break

    size_cache = {}; need_probe_ids = set()
    for _, _, fid, needs_merge, a_id, _ in video_by_h.values():
        need_probe_ids.add(fid)
        if needs_merge and a_id: need_probe_ids.add(a_id)
    for _, fid, _ in fallback_generic_videos[:4]: need_probe_ids.add(fid)
    if mp3_src_id: need_probe_ids.add(mp3_src_id)

    to_fetch = []
    for fid in need_probe_ids:
        f = fmt_by_id.get(fid)
        if not f: continue
        sz = f.get("filesize") or f.get("filesize_approx") or 0
        if sz and sz > 0: size_cache[fid] = int(sz)
        else: to_fetch.append((fid, f))

    if to_fetch:
        def _probe_item(pair):
            fid_k, f_obj = pair
            hdrs = {}
            if isinstance(info_headers, dict): hdrs.update(info_headers)
            if isinstance(f_obj.get("http_headers"), dict): hdrs.update(f_obj.get("http_headers"))
            sz_k = probe_url_size(f_obj.get("url"), hdrs)
            if sz_k <= 0 and dur > 0:
                br = f_obj.get("tbr") or f_obj.get("vbr") or f_obj.get("abr") or 0
                if br and br > 0: sz_k = int((float(br) * 1000.0 / 8.0) * dur)
            return fid_k, sz_k
        try:
            with ThreadPoolExecutor(max_workers=min(6, len(to_fetch))) as ex:
                for fid_k, sz_k in ex.map(_probe_item, to_fetch):
                    if sz_k and sz_k > 0: size_cache[fid_k] = int(sz_k)
        except Exception: pass

    video_items = []
    if any(qh >= 480 for qh in video_by_h):
        video_by_h = {qh: v for qh, v in video_by_h.items() if qh >= 480}
    for q, (_, _, fid, needs_merge, a_id, v_ext) in sorted(video_by_h.items(), key=lambda x: x[0], reverse=True):
        v_sz = size_cache.get(fid, 0); a_sz = size_cache.get(a_id, 0) if (needs_merge and a_id) else 0
        total_sz = (v_sz + a_sz) if v_sz > 0 else 0
        out_ext = "mp4" if v_ext in ("m3u8", "ts", "") else v_ext
        video_items.append(("v", f"Video {res_label(q)} {out_ext.upper()}{fmt_size(total_sz)}", fid, needs_merge, a_id, out_ext, 0))

    if not video_items and fallback_generic_videos:
        seen = set()
        for h, fid, out_ext in sorted(fallback_generic_videos, key=lambda x: x[0], reverse=True)[:5]:
            if fid in seen: continue
            seen.add(fid)
            video_items.append(("v", f"Video {f'{h}p ' if h > 0 else 'Direct '}{out_ext.upper()}{fmt_size(size_cache.get(fid, 0))}", fid, False, None, out_ext, 0))

    if dur <= 0:
        for fid in need_probe_ids:
            sz_k = size_cache.get(fid, 0); f_obj = fmt_by_id.get(fid) or {}
            br = f_obj.get("tbr") or f_obj.get("abr") or f_obj.get("vbr") or 0
            if sz_k > 0 and br and float(br) > 0:
                dur = (sz_k * 8.0) / (float(br) * 1000.0)
                if dur > 0: break

    mp3_items = []
    if mp3_src_id:
        for kbps in (320, 256, 192, 128):
            est = int(dur * (kbps * 1000.0 / 8.0)) if dur > 0 else 0
            mp3_items.append(("mp3", f"MP3 {kbps}k{fmt_size(est)}", mp3_src_id, False, None, "mp3", kbps))
    return video_items, mp3_items


def probe_photo_or_pdf(url, custom_headers=None):
    import urllib.request, urllib.parse, html as _html
    hdrs = {
        "User-Agent": "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
        "Accept": "*/*",
    }
    if custom_headers:
        hdrs.update(custom_headers)
    low_path = urllib.parse.urlparse(url).path.lower()
    # Direct Audio link (M4A/M4/MP3/AAC/WAV/OGG/OPUS/FLAC)
    for ext, lbl in ((".m4a", "Audio (M4A)"), (".m4", "Audio (M4A)"), (".m4b", "Audio (M4A)"), (".m4r", "Audio (M4A)"), (".mp3", "Audio (MP3)"), (".aac", "Audio (AAC)"), (".wav", "Audio (WAV)"), (".ogg", "Audio (OGG)"), (".opus", "Audio (OPUS)"), (".flac", "Audio (FLAC)")):
        if low_path.endswith(ext):
            clean_ext = "m4a" if ext in (".m4", ".m4b", ".m4r") else ext.lstrip(".")
            name = os.path.basename(urllib.parse.urlparse(url).path) or f"Audio.{clean_ext}"
            return name, [(lbl, url, clean_ext)]

    # Direct PDF or Image link
    for ext, lbl in ((".pdf", "PDF Document"), (".jpg", "Photo (JPG)"), (".jpeg", "Photo (JPG)"), (".png", "Photo (PNG)"), (".webp", "Photo (WEBP)"), (".gif", "Photo (GIF)")):
        if low_path.endswith(ext):
            clean_ext = ext.lstrip(".")
            if clean_ext == "jpeg": clean_ext = "jpg"
            name = os.path.basename(urllib.parse.urlparse(url).path) or f"Download.{clean_ext}"
            return name, [(lbl, url, clean_ext)]

    # Fetch page to check Content-Type or extract audio / HD photos / PDF links
    try:
        req = urllib.request.Request(url, headers=hdrs)
        with urllib.request.urlopen(req, timeout=12) as resp:
            ctype = (resp.headers.get("Content-Type") or "").lower()
            final_url = resp.geturl()
            if ctype.startswith("audio/") or "audio/mp4" in ctype or "x-m4a" in ctype:
                if "mpeg" in ctype or "mp3" in ctype: ext = "mp3"
                elif "ogg" in ctype: ext = "ogg"
                elif "opus" in ctype: ext = "opus"
                elif "wav" in ctype: ext = "wav"
                elif "flac" in ctype: ext = "flac"
                elif "aac" in ctype: ext = "aac"
                else: ext = "m4a"
                nm = os.path.basename(urllib.parse.urlparse(final_url).path) or f"Audio.{ext}"
                return nm, [(f"Audio ({ext.upper()})", final_url, ext)]
            if ctype.startswith("video/"):
                ext = "webm" if "webm" in ctype else "mp4"
                nm = os.path.basename(urllib.parse.urlparse(final_url).path) or f"Video.{ext}"
                return nm, [(f"Video ({ext.upper()})", final_url, ext)]
            if "application/pdf" in ctype:
                return "Document.pdf", [("PDF Document", final_url, "pdf")]
            if ctype.startswith("image/"):
                ext = ctype.split("/")[-1].split(";")[0].strip()
                if ext == "jpeg": ext = "jpg"
                if ext not in ("jpg", "png", "webp", "gif"): ext = "jpg"
                return f"Photo.{ext}", [(f"Photo ({ext.upper()})", final_url, ext)]
            raw = resp.read(350000).decode("utf-8", errors="ignore")
    except Exception:
        return None, []

    title_m = re.search(r'<meta[^>]+property=["\']og:title["\'][^>]+content=["\']([^"\']+)["\']', raw, re.I)
    if not title_m:
        title_m = re.search(r"<title[^>]*>([^<]+)</title>", raw, re.I)
    title = _html.unescape(title_m.group(1)).strip()[:60] if title_m else "Web Media"

    found = []
    seen = set()
    def _add(lbl, u, ext):
        u = _html.unescape(u).strip()
        if not u or u.startswith("data:"): return
        u = urllib.parse.urljoin(url, u)
        if u in seen: return
        seen.add(u)
        found.append((lbl, u, ext))

    audio_found = []
    for pat in (
        r'<meta[^>]+property=["\']og:audio(?::secure_url)?["\'][^>]+content=["\']([^"\']+)["\']',
        r'<meta[^>]+content=["\']([^"\']+)["\'][^>]+property=["\']og:audio(?::secure_url)?["\']',
        r'<(?:audio|source)[^>]+src=["\']([^"\']+\.(?:m4a|mp3|aac|wav|ogg|opus|flac)(?:\?[^"\']*)?)["\']',
    ):
        for m in re.finditer(pat, raw, re.I):
            au = _html.unescape(m.group(1)).strip()
            if au and not au.startswith("data:"):
                au = urllib.parse.urljoin(url, au)
                aext = "mp3"
                au_low = au.lower().split("?", 1)[0]
                for _ae in ("m4a", "mp3", "aac", "wav", "ogg", "opus", "flac"):
                    if au_low.endswith("." + _ae):
                        aext = _ae
                        break
                if au not in seen:
                    seen.add(au)
                    audio_found.append((f"Audio ({aext.upper()})", au, aext))
    if audio_found:
        return title, audio_found[:4]

    for pat in (
        r'<meta[^>]+property=["\']og:image(?::secure_url)?["\'][^>]+content=["\']([^"\']+)["\']',
        r'<meta[^>]+content=["\']([^"\']+)["\'][^>]+property=["\']og:image(?::secure_url)?["\']',
        r'<meta[^>]+name=["\']twitter:image["\'][^>]+content=["\']([^"\']+)["\']',
    ):
        for m in re.finditer(pat, raw, re.I):
            _add("Photo HD (Save)", m.group(1), "jpg")

    for m in re.finditer(r'href=["\']([^"\']+\.pdf(?:\?[^"\']*)?)["\']', raw, re.I):
        _add("PDF Document (Save)", m.group(1), "pdf")

    if not found:
        for m in re.finditer(r'<img[^>]+src=["\']([^"\']+\.(?:jpg|jpeg|png|webp)(?:\?[^"\']*)?)["\']', raw, re.I):
            u = m.group(1)
            if any(k in u.lower() for k in ("logo", "icon", "avatar", "sprite", "1x1")): continue
            _add("Photo (Save)", u, "jpg")
            if len(found) >= 3: break

    return title, found[:4]









_YTM_SOCK_PORT = 0
_YTM_URL_CACHE = {}
_YTM_SEARCH_CACHE = {}
_YTM_BROWSE_CACHE = {}
_YTM_BROWSE_CONT = {}
_YTM_SEARCH_CONT = {}
_YTM_SEEN_IDS = {}
_YTM_CONT_CACHE = {}
_YTM_REL_CACHE = {}
_YTM_INFLIGHT = {}
_YTM_FMT_CACHE = {}
_YTM_DL_JOBS = {}
_YTM_AUTH_COOKIE = ""
_YTM_AUTH_NAME = ""
_YTM_BRIDGE_TOKEN = ""
_YTM_BOT_FLAGGED_UNTIL = 0.0
_YTM_YDL_HOOKED_V302 = False
_YTM_YDL_TLS_V302 = threading.local()

def _write_yt_cookiefile_v302(raw_ck=None):
    try:
        import tempfile as _tf, time as _tm, uuid as _uu
        ck = (raw_ck if raw_ck is not None else _YTM_AUTH_COOKIE) or ""
        ck = ck.strip()
        if not ck or not any(k in ck for k in ("SAPISID=", "__Secure-3PSID=", "APISID=", "SID=")):
            return None
        exp = int(_tm.time()) + 86400 * 180
        lines = ["# Netscape HTTP Cookie File\n"]
        seen = set()
        for part in ck.split(";"):
            part = part.strip()
            if "=" not in part:
                continue
            k, v = part.split("=", 1)
            k, v = k.strip(), v.strip()
            if not k or not v or k in seen or "\n" in k or "\r" in k or "\n" in v or "\r" in v:
                continue
            seen.add(k)
            lines.append(f".youtube.com\tTRUE\t/\tTRUE\t{exp}\t{k}\t{v}\n")
        if len(lines) <= 1:
            return None
        cpath = os.path.join(_tf.gettempdir(), f"mt_yt_ck_{os.getpid()}_{_uu.uuid4().hex[:8]}.txt")
        with open(cpath, "w", encoding="utf-8") as _f:
            _f.writelines(lines)
        try: os.chmod(cpath, 0o600)
        except Exception: pass
        return cpath
    except Exception:
        return None

def _wipe_yt_cookiefile_v302(cpath):
    try:
        if cpath and os.path.isfile(cpath):
            try:
                sz = min(os.path.getsize(cpath), 131072)
                with open(cpath, "wb") as _wf:
                    if sz > 0: _wf.write(b"\x00" * sz)
            except Exception: pass
            os.remove(cpath)
    except Exception:
        pass

def _is_yt_bot_err_v302(msg):
    low = str(msg or "").lower()
    return ("not a bot" in low) or ("sign in to confirm" in low) or ("confirm you" in low and "bot" in low) or ("login_required" in low)

def _install_yt_auth_bot_retry_v302():
    global _YTM_YDL_HOOKED_V302
    if _YTM_YDL_HOOKED_V302:
        return
    try:
        import time as _tm, yt_dlp as _ydlp
        _orig_ei = _ydlp.YoutubeDL.extract_info
        def _mt_extract_info_v302(self, url, download=True, *args, **kwargs):
            global _YTM_BOT_FLAGGED_UNTIL
            u_str = str(url or "")
            is_yt = ("youtube.com" in u_str or "youtu.be" in u_str)
            already = getattr(_YTM_YDL_TLS_V302, "active", False)
            has_ck_param = bool((getattr(self, "params", None) or {}).get("cookiefile"))
            if not is_yt or already or has_ck_param:
                return _orig_ei(self, url, download=download, *args, **kwargs)

            def _try_auth_clients():
                ck_path = _write_yt_cookiefile_v302()
                if not ck_path:
                    return False, None, None
                last_ex = None
                _YTM_YDL_TLS_V302.active = True
                try:
                    base_p = dict(getattr(self, "params", None) or {})
                    for _cl in (["mweb", "web"], ["tv", "web"], ["web_safari", "web"]):
                        try:
                            ap = dict(base_p)
                            ea = dict(ap.get("extractor_args") or {})
                            yea = dict(ea.get("youtube") or {})
                            yea["player_client"] = list(_cl)
                            ea["youtube"] = yea
                            ap["extractor_args"] = ea
                            ap["cookiefile"] = ck_path
                            with _ydlp.YoutubeDL(ap) as _aydl:
                                _res = _orig_ei(_aydl, url, download=download, *args, **kwargs)
                            if download or (isinstance(_res, dict) and (_res.get("formats") or _res.get("url") or _res.get("entries"))):
                                return True, _res, None
                        except Exception as _ae:
                            last_ex = _ae
                    return False, None, last_ex
                finally:
                    _YTM_YDL_TLS_V302.active = False
                    _wipe_yt_cookiefile_v302(ck_path)

            if _YTM_AUTH_COOKIE and _tm.time() < _YTM_BOT_FLAGGED_UNTIL:
                ok_a, res_a, _ = _try_auth_clients()
                if ok_a:
                    return res_a

            try:
                res0 = _orig_ei(self, url, download=download, *args, **kwargs)
                if not download and _YTM_AUTH_COOKIE and (not isinstance(res0, dict) or (not res0.get("formats") and not res0.get("url") and not res0.get("entries"))):
                    ok_a, res_a, _ = _try_auth_clients()
                    if ok_a:
                        _YTM_BOT_FLAGGED_UNTIL = _tm.time() + 1800.0
                        return res_a
                return res0
            except Exception as ex0:
                if _is_yt_bot_err_v302(ex0):
                    _YTM_BOT_FLAGGED_UNTIL = _tm.time() + 1800.0
                    if _YTM_AUTH_COOKIE:
                        ok_a, res_a, ex_a = _try_auth_clients()
                        if ok_a:
                            return res_a
                        if ex_a is not None:
                            raise RuntimeError("YouTube bot-check: YT Music/YT Hub me Sign-In refresh karein (" + str(ex_a)[:120] + ")")
                    raise RuntimeError("YouTube IP bot-check: YT Music Account ya YT Hub me Sign-In karein (ya 5s Airplane Mode ON/OFF karein)")
                raise
        _ydlp.YoutubeDL.extract_info = _mt_extract_info_v302
        _YTM_YDL_HOOKED_V302 = True
    except Exception:
        pass

def _start_ytm_socket_bridge():
    global _YTM_SOCK_PORT, _YTM_AUTH_COOKIE, _YTM_AUTH_NAME, _YTM_BRIDGE_TOKEN
    if _YTM_SOCK_PORT:
        return _YTM_SOCK_PORT
    try:
        import os, re as _re, ssl, socket, hashlib, hmac, secrets, random, threading, subprocess as _sp, concurrent.futures as _cf, json, time, uuid, shutil, tempfile, urllib.parse, urllib.request
        _tok_cand = secrets.token_hex(16)
        try:
            from jnius import autoclass as _ytm_tok_ac
            _ytm_tok_ac("com.clipflowapps.clipflowsaver.ProAudioPlayer").setYtmBridgeToken(_tok_cand)
            _YTM_BRIDGE_TOKEN = _tok_cand
        except Exception:
            _YTM_BRIDGE_TOKEN = ""
        _install_yt_auth_bot_retry_v302()
        _SSL_CTX = _mt_verified_ssl_ctx()
        _YTDLP_CDIR = os.path.join(tempfile.gettempdir(), "ytdlp_cache")
        os.makedirs(_YTDLP_CDIR, exist_ok=True)
        _AUTH_FILE = os.path.join(_YTDLP_CDIR, "yt_auth_v124.json")
        # [MYTUBE_HOOK:PY_V160_UPGRADE_CLEAN]
        def _mytube_auto_clean_on_upgrade(_cdir, _ver="32.6"):
            try:
                import shutil as _sh
                os.makedirs(_cdir, exist_ok=True)
                _mf = os.path.join(_cdir, ".mytube_clean_ver")
                _prev = open(_mf, "r", encoding="utf-8").read().strip() if os.path.exists(_mf) else ""
                if _prev == _ver:
                    return
                _keep = {"yt_auth_v124.json", ".mytube_clean_ver"}
                for _nm in os.listdir(_cdir):
                    if _nm in _keep:
                        continue
                    _p = os.path.join(_cdir, _nm)
                    try:
                        if os.path.isdir(_p):
                            _sh.rmtree(_p, ignore_errors=True)
                        else:
                            os.remove(_p)
                    except Exception:
                        pass
                with open(_mf, "w", encoding="utf-8") as _f:
                    _f.write(_ver)
            except Exception:
                pass
        _mytube_auto_clean_on_upgrade(_YTDLP_CDIR, "32.6")
        def _get_sec_ctx():
            try:
                from jnius import autoclass as _sc_ac
                return _sc_ac("org.kivy.android.PythonActivity").mActivity, _sc_ac("com.clipflowapps.clipflowsaver.SecureStorageHelper")
            except Exception:
                return None, None
        def _save_yt_auth_secure(ck_val, nm_val):
            _act, _ssh = _get_sec_ctx()
            if _act is not None and _ssh is not None:
                try:
                    if ck_val:
                        _ssh.writeSecretFile(_act, "yt_auth_v124.enc", json.dumps({"cookie": ck_val, "name": nm_val}))
                    else:
                        _ssh.writeSecretFile(_act, "yt_auth_v124.enc", "")
                    if os.path.exists(_AUTH_FILE):
                        try: os.remove(_AUTH_FILE)
                        except Exception: pass
                    return
                except Exception:
                    pass
            try:
                if not ck_val and os.path.exists(_AUTH_FILE):
                    os.remove(_AUTH_FILE)
            except Exception:
                pass
        try:
            _act, _ssh = _get_sec_ctx()
            _raw_enc = str(_ssh.readSecretFile(_act, "yt_auth_v124.enc") or "").strip() if (_act is not None and _ssh is not None) else ""
            if _raw_enc:
                _ad = json.loads(_raw_enc)
                _YTM_AUTH_COOKIE = str(_ad.get("cookie") or "")
                _YTM_AUTH_NAME = str(_ad.get("name") or "")
                if os.path.exists(_AUTH_FILE):
                    try: os.remove(_AUTH_FILE)
                    except Exception: pass
            elif os.path.exists(_AUTH_FILE):
                _ad = json.loads(open(_AUTH_FILE, "r", encoding="utf-8").read())
                _YTM_AUTH_COOKIE = str(_ad.get("cookie") or "")
                _YTM_AUTH_NAME = str(_ad.get("name") or "")
                if _YTM_AUTH_COOKIE:
                    _save_yt_auth_secure(_YTM_AUTH_COOKIE, _YTM_AUTH_NAME)
        except Exception:
            pass

        _PREWARM_EXEC = _cf.ThreadPoolExecutor(max_workers=4)
        _STATUS_TXT = {
            200: "OK",
            206: "Partial Content",
            400: "Bad Request",
            403: "Forbidden",
            404: "Not Found",
            500: "Internal Server Error",
            502: "Bad Gateway",
        }
        _WEB_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        _REFRESH_MODS = [
            "",
            "latest new 2026",
            "nonstop jukebox mix",
            "trending viral hits",
            "slowed reverb lofi",
            "best romantic playlist",
            "unplugged acoustic mix",
            "top chartbusters mix",
            "evergreen superhit songs",
            "dj remix party mashup",
            "new hindi songs this week",
            "soulful melodic hits",
            "bollywood chart toppers",
            "indie pop hindi mix",
            "night drive chill songs",
            "heart touching sad romantic",
            "superhit full album jukebox",
            "fresh release music video",
        ]

        def _get_seen_pool(bucket_key):
            entry = _YTM_SEEN_IDS.get(bucket_key)
            if not entry:
                entry = {"set": set(), "order": []}
                _YTM_SEEN_IDS[bucket_key] = entry
            return entry

        def _record_seen_items(bucket_key, items_list):
            entry = _get_seen_pool(bucket_key)
            s = entry["set"]
            odr = entry["order"]
            for it in items_list:
                vid = it.get("id") if isinstance(it, dict) else str(it or "")
                if len(vid) == 11 and vid not in s:
                    s.add(vid)
                    odr.append(vid)
            if len(odr) > 500:
                drop = odr[:-420]
                del odr[:-420]
                for dv in drop:
                    s.discard(dv)

        def _pick_seed_vids(bucket_key, count=3):
            entry = _YTM_SEEN_IDS.get(bucket_key)
            if not entry or not entry["order"]:
                return []
            pool = entry["order"][-60:]
            return random.sample(pool, min(count, len(pool)))

        def _fmt_dur(sec):
            try:
                s = int(float(sec or 0))
                if s <= 0:
                    return ""
                m, r = divmod(s, 60)
                h, m = divmod(m, 60)
                return f"{h}:{m:02d}:{r:02d}" if h else f"{m}:{r:02d}"
            except Exception:
                return ""

        def _safe_fname(name, fallback):
            s = _re.sub(r'[\\/:*?"<>|\r\n]+', " ", str(name or "")).strip()
            s = _re.sub(r"\s+", " ", s)[:90].strip(" .")
            return s or str(fallback)

        def _build_sapisidhash(cookie_str, origin="https://www.youtube.com"):
            if not cookie_str:
                return ""
            m = _re.search(r'(?:^|;\s*)SAPISID=([^;\s]+)', cookie_str) or _re.search(r'(?:^|;\s*)__Secure-3PAPISID=([^;\s]+)', cookie_str)
            if not m:
                return ""
            sid = m.group(1).strip()
            ts = int(time.time())
            h = hashlib.sha1(f"{ts} {sid} {origin}".encode("utf-8")).hexdigest()
            return f"SAPISIDHASH {ts}_{h}"

        def _it_post(endpoint, payload, ua=None, timeout=7, use_auth=False):
            url = f"https://www.youtube.com/youtubei/v1/{endpoint}?prettyPrint=false"
            body = json.dumps(payload).encode("utf-8")
            hdrs = {
                "Content-Type": "application/json",
                "User-Agent": ua or _WEB_UA,
                "Origin": "https://www.youtube.com",
                "Referer": "https://www.youtube.com/",
                "Accept-Language": "en-IN,en;q=0.9",
            }
            if use_auth and _YTM_AUTH_COOKIE:
                hdrs["Cookie"] = _YTM_AUTH_COOKIE
                ah = _build_sapisidhash(_YTM_AUTH_COOKIE)
                if ah:
                    hdrs["Authorization"] = ah
                    hdrs["X-Origin"] = "https://www.youtube.com"
                    hdrs["X-Goog-AuthUser"] = "0"
            req = urllib.request.Request(url, data=body, headers=hdrs, method="POST")
            with urllib.request.urlopen(req, timeout=timeout, context=_SSL_CTX) as r:
                return json.loads(r.read().decode("utf-8", "ignore"))

        def _it_txt(obj):
            if not isinstance(obj, dict):
                return ""
            if "simpleText" in obj:
                return str(obj["simpleText"] or "").strip()
            if "runs" in obj and isinstance(obj["runs"], list):
                return "".join(str(x.get("text") or "") for x in obj["runs"] if isinstance(x, dict)).strip()
            if "content" in obj and isinstance(obj["content"], str):
                return obj["content"].strip()
            return ""

        def _extract_cont_token(data):
            tok = [""]
            def _walk(node):
                if tok[0]:
                    return
                if isinstance(node, dict):
                    cc = node.get("continuationCommand")
                    if isinstance(cc, dict) and isinstance(cc.get("token"), str) and len(cc["token"]) > 15:
                        tok[0] = cc["token"]
                        return
                    for v in node.values():
                        if isinstance(v, (dict, list)):
                            _walk(v)
                elif isinstance(node, list):
                    for x in node:
                        if isinstance(x, (dict, list)):
                            _walk(x)
            _walk(data)
            return tok[0]

        def _store_cont(ep, token, use_auth, seed_q, seen_ids):
            if len(_YTM_CONT_CACHE) > 80:
                oldest = sorted(_YTM_CONT_CACHE.keys(), key=lambda k: _YTM_CONT_CACHE[k].get("ts", 0))[:30]
                for ok in oldest:
                    _YTM_CONT_CACHE.pop(ok, None)
            cid = uuid.uuid4().hex[:10]
            _YTM_CONT_CACHE[cid] = {
                "ep": ep,
                "token": token or "",
                "auth": bool(use_auth),
                "seed_q": seed_q or "",
                "seen": set(seen_ids or []),
                "ts": time.time(),
            }
            return cid

        def _fetch_account_name():
            if not _YTM_AUTH_COOKIE:
                return ""
            try:
                payload = {
                    "context": {
                        "client": {
                            "clientName": "WEB",
                            "clientVersion": "2.20250116.11.00",
                            "hl": "en",
                            "gl": "IN",
                        }
                    }
                }
                data = _it_post("account/account_menu", payload, timeout=6, use_auth=True)
                found = [""]
                def _walk_acc(node):
                    if found[0]:
                        return
                    if isinstance(node, dict):
                        if "accountName" in node:
                            t = _it_txt(node.get("accountName"))
                            if t:
                                found[0] = t
                                return
                        for v in node.values():
                            if isinstance(v, (dict, list)):
                                _walk_acc(v)
                    elif isinstance(node, list):
                        for x in node:
                            if isinstance(x, (dict, list)):
                                _walk_acc(x)
                _walk_acc(data)
                return found[0] or "YouTube Account"
            except Exception:
                return "YouTube Account"

        _YTM_SUGGEST_CACHE_V186 = {}
        _DIVERSE_MUSIC_POOLS_V186 = [
            "Latest Bollywood hit official video song 2026",
            "New Punjabi hit official music video 2026",
            "Shreya Ghoshal Bollywood official video song",
            "Atif Aslam romantic official video song",
            "KK Bollywood evergreen official song",
            "Sonu Nigam hit official video song",
            "Diljit Dosanjh official music video",
            "AP Dhillon official music video song",
            "Vishal Mishra Bollywood official video song",
            "Darshan Raval romantic official video song",
            "Jubin Nautiyal official video song",
            "Mohit Chauhan Bollywood official video song",
            "A R Rahman Hindi official video song",
            "Pritam Bollywood hit official song",
            "Rahat Fateh Ali Khan Sufi official song",
            "Nusrat Fateh Ali Khan qawwali song",
            "Coke Studio India official song",
            "90s Bollywood Kumar Sanu Udit Narayan official song",
            "2000s Bollywood romantic hit official video song",
            "Indian Indie pop official music video",
            "Armaan Malik romantic official video song",
            "Sunidhi Chauhan Bollywood official video song",
            "Kishore Kumar evergreen Hindi official song",
            "B Praak Hindi Punjabi official video song",
        ]
        _SONG_NOISE_V186 = {
            "official", "video", "audio", "song", "songs", "full", "hd", "4k", "8k", "uhd",
            "lyrical", "lyric", "lyrics", "with", "new", "latest", "hit", "hits", "hindi",
            "bollywood", "punjabi", "best", "top", "slowed", "reverb", "lofi", "lo", "fi",
            "remix", "dj", "cover", "unplugged", "acoustic", "version", "female", "male",
            "reprise", "live", "status", "whatsapp", "ringtone", "bgm", "instrumental",
            "karaoke", "8d", "3d", "bass", "boosted", "ft", "feat", "featuring", "prod",
            "by", "from", "the", "movie", "film", "music", "tseries", "series", "zee",
            "sony", "tips", "saregama", "yrf", "speed", "records", "originals", "studio",
            "2020", "2021", "2022", "2023", "2024", "2025", "2026", "2027", "x", "vs",
            "and", "ki", "ka", "ke", "se", "me", "mein", "hai", "ho", "a", "an", "of", "in",
            "on", "to", "for", "track", "single", "musicvideo", "mv", "teaser", "promo",
        }
        _MIX_BAD_V186 = (
            "mashup", "jukebox", "nonstop", "non-stop", "non stop", "megamix", "mega mix",
            "full album", "back to back", "best of ", "top 10", "top 15", "top 20", "top 25",
            "top 30", "top 50", "top 100", "all songs", "songs collection", "hit songs",
            "1 hour", "2 hour", "30 min", "dj mix", "party mix", "love mix", "romantic mix",
            "sad mix", "lofi mix", "slowed mix", "medley", "unplugged mix", "evergreen hits",
            "superhit songs", "hits of ", "playlist", "continuous mix", "audio jukebox",
        )

        def _parse_dur_sec_v186(dur_str):
            try:
                parts = [int(p) for p in str(dur_str or "").strip().split(":") if p.isdigit()]
                if len(parts) == 3:
                    return parts[0] * 3600 + parts[1] * 60 + parts[2]
                if len(parts) == 2:
                    return parts[0] * 60 + parts[1]
            except Exception:
                pass
            return 0

        def _song_sig_v186(title):
            import re as _r186
            raw = str(title or "").strip().lower()
            if not raw:
                return "", set()
            clean_all = _r186.sub(r"\([^)]*\)|\[[^\]]*\]|\{[^}]*\}|【[^】]*】", " ", raw)
            segs = [s.strip() for s in _r186.split(r"\||\s[-–—]\s|//|:", clean_all) if s.strip()]
            primary_src = segs[0] if segs else clean_all
            p_words = [w for w in _r186.findall(r"[a-z0-9\u0900-\u097f]+", primary_src) if len(w) >= 2 and w not in _SONG_NOISE_V186]
            if not p_words and len(segs) > 1:
                p_words = [w for w in _r186.findall(r"[a-z0-9\u0900-\u097f]+", segs[1]) if len(w) >= 2 and w not in _SONG_NOISE_V186]
            a_words = [w for w in _r186.findall(r"[a-z0-9\u0900-\u097f]+", clean_all) if len(w) >= 2 and w not in _SONG_NOISE_V186]
            pkey = " ".join(p_words[:3]) if p_words else " ".join(a_words[:3])
            return pkey, set(p_words[:6] or a_words[:6])

        def _is_same_song_v186(pk1, ts1, pk2, ts2):
            if not pk1 or not pk2:
                return False
            if pk1 == pk2:
                return True
            w1 = pk1.split()
            w2 = pk2.split()
            if len(w1) >= 2 and len(w2) >= 2 and w1[0] == w2[0] and w1[1] == w2[1]:
                return True
            if len(w1) == 1 and len(w1[0]) >= 5 and w2 and w1[0] == w2[0]:
                return True
            if len(w2) == 1 and len(w2[0]) >= 5 and w1 and w1[0] == w2[0]:
                return True
            if ts1 and ts2:
                inter = len(ts1 & ts2)
                uni = len(ts1 | ts2)
                if uni > 0 and (inter / float(uni)) >= 0.55:
                    return True
                if min(len(ts1), len(ts2)) >= 2 and (inter / float(min(len(ts1), len(ts2)))) >= 0.75:
                    return True
            return False

        def _norm_artist_v186(artist):
            import re as _r186
            s = str(artist or "").strip().lower()
            s = _r186.sub(r"\b(topic|official|music|vevo|records|channel|india|entertainment|studios?)\b", " ", s)
            s = _r186.sub(r"[^a-z0-9\u0900-\u097f]+", " ", s).strip()
            return s or "unknown"

        def _diversify_music_items_v186(items, query="", max_per_artist=2, allow_mix=None, seed_title="", seed_artist="", limit=28):
            if not items:
                return []
            ql = str(query or "").lower()
            if allow_mix is None:
                allow_mix = any(k in ql for k in ("mashup", "jukebox", "nonstop", "non-stop", "megamix", " mix", "mix ", "playlist", "medley", "full album", "1 hour"))
            allow_long = allow_mix or any(k in ql for k in ("qawwali", "bhajan", "classical", "raag", "concert", "live", "katha", "hanuman", "sunderkand", "aarti", "podcast", "ghazal"))
            allow_short = any(k in ql for k in ("status", "ringtone", "shorts", "teaser", "promo"))

            seed_pk, seed_ts = _song_sig_v186(seed_title) if seed_title else ("", set())
            seed_art_n = _norm_artist_v186(seed_artist) if seed_artist else ""

            kept = []
            backup = []
            seen_ids = set()
            seen_sigs = []
            if seed_pk:
                seen_sigs.append((seed_pk, seed_ts))
            artist_counts = {}

            for it in items:
                if not isinstance(it, dict):
                    continue
                vid = str(it.get("id") or "").strip()
                title = str(it.get("title") or "").strip()
                artist = str(it.get("artist") or "YouTube Music").strip()
                dur = str(it.get("duration") or "").strip()
                if len(vid) != 11 or not title or vid in seen_ids:
                    continue
                tl = title.lower()
                dsec = _parse_dur_sec_v186(dur)

                if not allow_mix and any(b in tl for b in _MIX_BAD_V186):
                    continue
                if not allow_long and dsec >= 600:
                    continue
                if not allow_short and 0 < dsec < 45:
                    continue

                pk, ts = _song_sig_v186(title)
                if any(_is_same_song_v186(pk, ts, spk, sts) for spk, sts in seen_sigs):
                    continue

                art_n = _norm_artist_v186(artist)
                art_explicit = bool(art_n and len(art_n) >= 4 and art_n in ql)
                cap = 99 if art_explicit else max_per_artist
                if seed_art_n and art_n == seed_art_n and not art_explicit:
                    cap = min(cap, 1)

                seen_ids.add(vid)
                seen_sigs.append((pk, ts))
                it_copy = dict(it)
                if not allow_mix:
                    it_copy["isMix"] = False

                if artist_counts.get(art_n, 0) < cap:
                    artist_counts[art_n] = artist_counts.get(art_n, 0) + 1
                    kept.append((art_n, it_copy))
                else:
                    backup.append((art_n, it_copy))

            if len(kept) < min(10, limit) and backup:
                for pair in backup:
                    kept.append(pair)
                    if len(kept) >= limit:
                        break

            # Round-robin interleave by artist so same singer/channel NEVER appears back-to-back
            buckets = []
            bmap = {}
            for art_n, obj in kept:
                if art_n not in bmap:
                    bmap[art_n] = []
                    buckets.append(bmap[art_n])
                bmap[art_n].append(obj)

            out = []
            while buckets and len(out) < limit:
                next_buckets = []
                for b in buckets:
                    if b and len(out) < limit:
                        out.append(b.pop(0))
                    if b:
                        next_buckets.append(b)
                buckets = next_buckets
            return out

        def _fetch_multi_diverse_v186(rev=0, n_pools=4, limit=30):
            import random as _rnd186
            from concurrent.futures import ThreadPoolExecutor as _TPE186
            pools = list(_DIVERSE_MUSIC_POOLS_V186)
            if rev > 0:
                _rnd186.shuffle(pools)
            else:
                shift = (int(time.time() // 900) * 3) % len(pools)
                pools = pools[shift:] + pools[:shift]
                _rnd186.shuffle(pools[:12])
            chosen = pools[:n_pools]
            batches = []
            with _TPE186(max_workers=n_pools) as ex:
                futs = [ex.submit(_innertube_search_ex, pq, 14) for pq in chosen]
                first_tok = ""
                for fu in futs:
                    try:
                        b_items, b_tok = fu.result(timeout=7)
                        if b_items:
                            batches.append(b_items)
                        if not first_tok and b_tok:
                            first_tok = b_tok
                    except Exception:
                        pass
            merged = []
            max_len = max((len(b) for b in batches), default=0)
            for idx in range(max_len):
                for b in batches:
                    if idx < len(b):
                        merged.append(b[idx])
            div = _diversify_music_items_v186(merged, query="", max_per_artist=1, allow_mix=False, limit=limit)
            return div, first_tok

        def _fetch_yt_suggestions_v186(q):
            import json as _j186, ssl as _ssl186, urllib.request as _ur186, urllib.parse as _up186, re as _r186
            qk = str(q or "").strip()
            if not qk:
                return []
            kl = qk.lower()
            now = time.time()
            cached = _YTM_SUGGEST_CACHE_V186.get(kl)
            if cached and now < cached[1]:
                return cached[0]
            ctx = _mt_verified_ssl_ctx()
            enc = _up186.quote(qk)
            ua = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            out = []
            for ep in (
                f"https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=en&gl=IN&q={enc}",
                f"https://suggestqueries-clients6.youtube.com/complete/search?client=firefox&ds=yt&hl=en&gl=IN&q={enc}",
            ):
                try:
                    req = _ur186.Request(ep, headers={"User-Agent": ua, "Accept": "application/json,*/*"})
                    with _ur186.urlopen(req, timeout=3, context=ctx) as resp:
                        raw = resp.read(65536).decode("utf-8", errors="ignore").strip()
                    if not raw:
                        continue
                    if not raw.startswith("["):
                        m_j = _r186.search(r"(\[.*\])", raw, _r186.S)
                        if m_j:
                            raw = m_j.group(1)
                    arr = _j186.loads(raw)
                    if isinstance(arr, list) and len(arr) >= 2 and isinstance(arr[1], list):
                        seen_s = set()
                        for el in arr[1]:
                            s = str(el[0] if isinstance(el, list) and el else el).strip()
                            if s and s.lower() not in seen_s:
                                seen_s.add(s.lower())
                                out.append(s)
                            if len(out) >= 8:
                                break
                    if out:
                        break
                except Exception:
                    continue
            if out:
                if len(_YTM_SUGGEST_CACHE_V186) > 120:
                    _YTM_SUGGEST_CACHE_V186.clear()
                _YTM_SUGGEST_CACHE_V186[kl] = (out, now + 300)
            return out

        def _extract_videos_from_tree(data, limit=25, skip_ids=None):
            items = []
            seen = set(skip_ids or [])

            def _add(vid, title, artist, dur, views, is_mix=False):
                if len(vid) != 11 or vid in seen or not title:
                    return
                seen.add(vid)
                items.append({
                    "id": vid,
                    "title": title,
                    "artist": artist or "YouTube Music",
                    "duration": dur or "3:30",
                    "views": views or "",
                    "thumb": f"https://i.ytimg.com/vi/{vid}/mqdefault.jpg",
                    "isMix": bool(is_mix),
                })

            def _walk(node):
                if len(items) >= limit:
                    return
                if isinstance(node, dict):
                    for key in ("videoRenderer", "gridVideoRenderer", "compactVideoRenderer", "playlistVideoRenderer"):
                        vr = node.get(key)
                        if isinstance(vr, dict):
                            vid = str(vr.get("videoId") or "")
                            title = _it_txt(vr.get("title"))
                            artist = _it_txt(vr.get("ownerText")) or _it_txt(vr.get("shortBylineText")) or _it_txt(vr.get("longBylineText")) or "YouTube Music"
                            dur = _it_txt(vr.get("lengthText"))
                            views = _it_txt(vr.get("shortViewCountText")) or _it_txt(vr.get("viewCountText"))
                            pub = _it_txt(vr.get("publishedTimeText"))
                            meta_v = f"{views} · {pub}" if (views and pub) else (views or pub)
                            _add(vid, title, artist, dur, meta_v)
                            return
                    lv = node.get("lockupViewModel")
                    if isinstance(lv, dict):
                        cid = str(lv.get("contentId") or "")
                        if len(cid) == 11:
                            meta = (lv.get("metadata") or {}).get("lockupMetadataViewModel") or {}
                            title = _it_txt(meta.get("title"))
                            artist = "YouTube Music"
                            views = ""
                            rows = ((meta.get("metadata") or {}).get("contentMetadataViewModel") or {}).get("metadataRows") or []
                            if rows and isinstance(rows[0], dict):
                                parts = rows[0].get("metadataParts") or []
                                if parts and isinstance(parts[0], dict):
                                    at = _it_txt(parts[0].get("text"))
                                    if at:
                                        artist = at
                            if len(rows) > 1 and isinstance(rows[1], dict):
                                parts2 = rows[1].get("metadataParts") or []
                                if parts2 and isinstance(parts2[0], dict):
                                    views = _it_txt(parts2[0].get("text"))
                            ctype = str(lv.get("contentType") or "")
                            is_m = ("MIX" in ctype or "PLAYLIST" in ctype)
                            _add(cid, title, artist, "50+ videos" if is_m else "3:30", views, is_mix=is_m)
                            return
                    for v in node.values():
                        if isinstance(v, (dict, list)):
                            _walk(v)
                elif isinstance(node, list):
                    for x in node:
                        if isinstance(x, (dict, list)):
                            _walk(x)

            _walk(data)
            return items

        def _prewarm_vids(vlist):
            if not vlist:
                return
            def _one(pv):
                if not pv or len(pv) != 11 or pv in _YTM_FMT_CACHE or pv in _YTM_INFLIGHT:
                    return
                _YTM_INFLIGHT[pv] = True
                try:
                    _extract_formats_info(pv, force=False)
                except Exception:
                    pass
                finally:
                    _YTM_INFLIGHT.pop(pv, None)
            for _pv in list(vlist)[:6]:
                try:
                    _PREWARM_EXEC.submit(_one, _pv)
                except Exception:
                    pass

        def _innertube_search_ex(q, limit=25, skip_ids=None):
            payload = {
                "context": {
                    "client": {
                        "clientName": "WEB",
                        "clientVersion": "2.20250116.11.00",
                        "hl": "en",
                        "gl": "IN",
                    }
                },
                "query": q,
            }
            data = _it_post("search", payload, timeout=9, use_auth=bool(_YTM_AUTH_COOKIE))
            items = _extract_videos_from_tree(data, limit=limit, skip_ids=skip_ids)
            tok = _extract_cont_token(data)
            return items, tok

        def _extract_radio_panel_v25(node, out, seen, skip_ids, limit=40):
            if len(out) >= limit:
                return
            if isinstance(node, dict):
                ppr = node.get("playlistPanelVideoRenderer")
                if isinstance(ppr, dict):
                    v = str(ppr.get("videoId") or "").strip()
                    if len(v) == 11 and v not in seen and v not in skip_ids:
                        title = ""
                        t_obj = ppr.get("title") or {}
                        if isinstance(t_obj, dict):
                            title = str(t_obj.get("simpleText") or "").strip()
                            if not title and isinstance(t_obj.get("runs"), list):
                                title = "".join(str(r.get("text") or "") for r in t_obj["runs"] if isinstance(r, dict)).strip()
                        artist = ""
                        for ak in ("longBylineText", "shortBylineText"):
                            a_obj = ppr.get(ak) or {}
                            if isinstance(a_obj, dict) and isinstance(a_obj.get("runs"), list):
                                parts = []
                                for r in a_obj["runs"]:
                                    if not isinstance(r, dict):
                                        continue
                                    tx = str(r.get("text") or "").strip()
                                    if tx in ("•", "·", "-", "|", ""):
                                        if parts:
                                            break
                                        continue
                                    if re.search(r"\b(views?|ago|subscribers?)\b", tx, re.I):
                                        continue
                                    parts.append(tx)
                                    if len(parts) >= 2:
                                        break
                                artist = "".join(parts).strip()
                                if artist:
                                    break
                        dur = ""
                        l_obj = ppr.get("lengthText") or {}
                        if isinstance(l_obj, dict):
                            dur = str(l_obj.get("simpleText") or "").strip()
                            if not dur and isinstance(l_obj.get("runs"), list):
                                dur = "".join(str(r.get("text") or "") for r in l_obj["runs"] if isinstance(r, dict)).strip()
                        if title:
                            seen.add(v)
                            out.append({
                                "id": v,
                                "title": title,
                                "artist": artist or "YouTube Music",
                                "duration": dur,
                                "thumb": f"https://i.ytimg.com/vi/{v}/hqdefault.jpg",
                                "isMix": False,
                            })
                            if len(out) >= limit:
                                return
                for val in node.values():
                    if isinstance(val, (dict, list)):
                        _extract_radio_panel_v25(val, out, seen, skip_ids, limit)
                        if len(out) >= limit:
                            return
            elif isinstance(node, list):
                for val in node:
                    if isinstance(val, (dict, list)):
                        _extract_radio_panel_v25(val, out, seen, skip_ids, limit)
                        if len(out) >= limit:
                            return

        def _detect_song_mood_v25(title, artist=""):
            s = f"{title or ''} {artist or ''}".lower()
            moods = [
                ("sad heartbreak hindi", ("sad", "dard", "bewafa", "judai", "tanhai", "rona", "aansu", "breakup", "heartbreak", "alvida", "khamoshi", "dil toot", "dhokha", "channa mereya", "agar tum saath", "hamari adhuri", "bekhayali", "kabira", "tujhe bhula", "bhula dena", "humnava", "phir bhi tumko")),
                ("romantic love hindi", ("love", "romantic", "ishq", "pyar", "pyaar", "mohabbat", "dil", "sanam", "jogi", "humdard", "tera ban", "kesariya", "tum hi ho", "raabta", "janam", "sajna", "dhadkan", "shaadi", "saiyaara", "shayad", "chaahat", "chahat", "mera mann", "jeene laga", "pehla nasha", "tum se hi", "dilruba", "humsafar")),
                ("sufi qawwali", ("sufi", "qawwali", "nusrat", "rahat fateh", "maula", "kun faya", "khwaja", "chhaap tilak", "afreen", "mere rashke")),
                ("bhajan devotional", ("bhajan", "aarti", "chalisa", "mantra", "shiv", "krishna", "radha", "ram ", "hanuman", "shri ", "stotra", "kirtan", "devotional", "upanishad", "upnishad", "satsang", "pravachan", "guru")),
                ("lofi chill slowed reverb", ("lofi", "lo-fi", "slowed", "reverb", "chill", "aesthetic")),
                ("punjabi", ("punjabi", "sidhu", "karan aujla", "diljit", "ammy virk", "ap dhillon", "shubh", "b praak", "jatt", "patiala")),
                ("party dance bollywood", ("party", "dj ", "remix", "dance", "club", "badshah", "honey singh", "nach")),
                ("90s evergreen retro hindi", ("90s", "80s", "kumar sanu", "udit narayan", "alka yagnik", "kishore kumar", "lata mangeshkar", "mohammed rafi", "mukesh", "old song", "evergreen")),
            ]
            for label, kws in moods:
                if any(k in s for k in kws):
                    return label
            return "bollywood hindi"

        def _ytm_radio_next_v25(vid, limit=36, skip_ids=None):
            sk = set(skip_ids or [])
            sk.add(vid)
            out = []
            seen = set()
            try:
                body = json.dumps({
                    "context": {
                        "client": {
                            "clientName": "WEB_REMIX",
                            "clientVersion": "1.20250219.01.00",
                            "hl": "en",
                            "gl": "IN",
                        }
                    },
                    "videoId": vid,
                    "playlistId": f"RDAMVM{vid}",
                    "enablePersistentPlaylistPanel": True,
                    "isAudioOnly": True,
                }).encode("utf-8")
                req = urllib.request.Request(
                    "https://music.youtube.com/youtubei/v1/next?prettyPrint=false",
                    data=body,
                    headers={
                        "Content-Type": "application/json",
                        "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
                        "Origin": "https://music.youtube.com",
                        "Referer": "https://music.youtube.com/",
                        "X-YouTube-Client-Name": "67",
                        "X-YouTube-Client-Version": "1.20250219.01.00",
                    },
                )
                with urllib.request.urlopen(req, timeout=7) as resp:
                    data = json.loads(resp.read().decode("utf-8", errors="ignore"))
                _extract_radio_panel_v25(data, out, seen, sk, limit=limit)
            except Exception:
                pass
            return out

        def _innertube_related(vid, limit=28, skip_ids=None):
            sk = set(skip_ids or [])
            sk.add(vid)
            items = _ytm_radio_next_v25(vid, limit=limit, skip_ids=sk)
            if len(items) >= 8:
                return items[:limit]
            seen = {x["id"] for x in items}
            try:
                payload_rd = {
                    "context": {
                        "client": {
                            "clientName": "WEB",
                            "clientVersion": "2.20250116.11.00",
                            "hl": "en",
                            "gl": "IN",
                        }
                    },
                    "videoId": vid,
                    "playlistId": f"RD{vid}",
                }
                data_rd = _it_post("next", payload_rd, timeout=8, use_auth=bool(_YTM_AUTH_COOKIE))
                _extract_radio_panel_v25(data_rd, items, seen, sk, limit=limit)
                if len(items) >= 8:
                    return items[:limit]
            except Exception:
                pass
            try:
                payload = {
                    "context": {
                        "client": {
                            "clientName": "WEB",
                            "clientVersion": "2.20250116.11.00",
                            "hl": "en",
                            "gl": "IN",
                        }
                    },
                    "videoId": vid,
                }
                data = _it_post("next", payload, timeout=8, use_auth=bool(_YTM_AUTH_COOKIE))
                extra = _extract_videos_from_tree(data, limit=limit, skip_ids=sk | seen)
                items.extend(extra)
            except Exception:
                pass
            return items[:limit]

        def _innertube_browse_ex(btype, force=False, rev=0):
            if not _YTM_AUTH_COOKIE:
                return [], "", "not_signed_in"
            now = time.time()
            ck = f"{btype}:{len(_YTM_AUTH_COOKIE)}"
            seen_set = _get_seen_pool(ck)["set"]

            if not force and rev == 0 and ck in _YTM_BROWSE_CACHE:
                cached, cid, exp = _YTM_BROWSE_CACHE[ck]
                if cached and now < exp:
                    return cached, cid, ""

            bid_map = {
                "home": "FEwhat_to_watch",
                "subs": "FEsubscriptions",
                "history": "FEhistory",
                "liked": "VLLL",
                "watchlater": "VLWL",
                "playlists": "FElibrary",
            }
            bid = bid_map.get(btype, "FEwhat_to_watch")
            web_ctx = {
                "client": {
                    "clientName": "WEB",
                    "clientVersion": "2.20250116.11.00",
                    "hl": "en",
                    "gl": "IN",
                }
            }
            try:
                items = []
                tok = ""
                if not (force or rev > 0):
                    data = _it_post("browse", {"context": web_ctx, "browseId": bid}, timeout=7, use_auth=True)
                    items = _extract_videos_from_tree(data, limit=30)
                    tok = _extract_cont_token(data)
                    if tok:
                        _YTM_BROWSE_CONT[ck] = tok
                else:
                    local_seen = set(seen_set)
                    saved_tok = _YTM_BROWSE_CONT.get(ck, "")

                    def _job_cont():
                        if not saved_tok:
                            return [], ""
                        try:
                            dc = _it_post("browse", {"context": web_ctx, "continuation": saved_tok}, timeout=7, use_auth=True)
                            return _extract_videos_from_tree(dc, limit=32, skip_ids=local_seen), _extract_cont_token(dc)
                        except Exception:
                            return [], ""

                    def _job_fresh():
                        try:
                            df = _it_post("browse", {"context": web_ctx, "browseId": bid}, timeout=7, use_auth=True)
                            return _extract_videos_from_tree(df, limit=32, skip_ids=local_seen), _extract_cont_token(df)
                        except Exception:
                            return [], ""

                    def _job_rel(svid):
                        try:
                            return _innertube_related(svid, limit=24, skip_ids=local_seen), ""
                        except Exception:
                            return [], ""

                    seeds = _pick_seed_vids(ck, count=2)
                    with _cf.ThreadPoolExecutor(max_workers=4) as bex:
                        futs = [bex.submit(_job_cont), bex.submit(_job_fresh)]
                        for sv in seeds:
                            futs.append(bex.submit(_job_rel, sv))
                        for idx_f, fut in enumerate(futs):
                            got, ntok = fut.result()
                            if idx_f == 0:
                                if ntok:
                                    _YTM_BROWSE_CONT[ck] = ntok
                                    tok = ntok
                                elif saved_tok:
                                    _YTM_BROWSE_CONT.pop(ck, None)
                            elif idx_f == 1 and ntok and not tok:
                                _YTM_BROWSE_CONT[ck] = ntok
                                tok = ntok
                            for it in got:
                                if it["id"] not in local_seen:
                                    local_seen.add(it["id"])
                                    items.append(it)

                    if len(items) < 24:
                        extra_seeds = _pick_seed_vids(ck, count=3)
                        with _cf.ThreadPoolExecutor(max_workers=3) as bex2:
                            for got, _ in bex2.map(_job_rel, extra_seeds):
                                for it in got:
                                    if it["id"] not in local_seen:
                                        local_seen.add(it["id"])
                                        items.append(it)

                _record_seen_items(ck, items)
                cid = _store_cont("browse", tok, True, "", seen_set)
                if items:
                    _YTM_BROWSE_CACHE[ck] = (items, cid, now + 240)
                    _prewarm_vids([it["id"] for it in items[:4]])
                return items, cid, ""
            except Exception as ex:
                return [], "", str(ex)[:110]

        def _load_more_items(cid, last_id, seed_q):
            entry = _YTM_CONT_CACHE.get(cid) if cid else None
            seen = set(entry["seen"]) if entry else set()
            if last_id and len(last_id) == 11:
                seen.add(last_id)
            eff_q = (entry.get("seed_q") if entry else "") or seed_q or ""
            items = []
            new_tok = ""
            ep = entry.get("ep", "search") if entry else "search"
            use_auth = entry.get("auth", False) if entry else False

            if entry and entry.get("token"):
                try:
                    payload = {
                        "context": {
                            "client": {
                                "clientName": "WEB",
                                "clientVersion": "2.20250116.11.00",
                                "hl": "en",
                                "gl": "IN",
                            }
                        },
                        "continuation": entry["token"],
                    }
                    data = _it_post(ep, payload, timeout=7, use_auth=use_auth)
                    items = _extract_videos_from_tree(data, limit=24, skip_ids=seen)
                    new_tok = _extract_cont_token(data)
                except Exception:
                    items = []

            if len(items) < 6 and last_id and len(last_id) == 11:
                try:
                    rel = _innertube_related(last_id, limit=22, skip_ids=seen)
                    for r_it in rel:
                        if r_it["id"] not in seen:
                            seen.add(r_it["id"])
                            items.append(r_it)
                except Exception:
                    pass

            if len(items) < 6 and eff_q:
                try:
                    mod = random.choice(_REFRESH_MODS[1:])
                    more_s, tok_s = _innertube_search_ex(f"{eff_q} {mod}".strip(), limit=22, skip_ids=seen)
                    for s_it in more_s:
                        if s_it["id"] not in seen:
                            seen.add(s_it["id"])
                            items.append(s_it)
                    if not new_tok:
                        new_tok = tok_s
                except Exception:
                    pass

            for it in items:
                seen.add(it["id"])
            new_cid = _store_cont(ep, new_tok, use_auth, eff_q, seen)
            if items:
                _prewarm_vids([it["id"] for it in items[:4]])
            return items, new_cid

        def _innertube_action(action, vid):
            if not _YTM_AUTH_COOKIE:
                return False, "Sign in required"
            base_ctx = {
                "client": {
                    "clientName": "WEB",
                    "clientVersion": "2.20250116.11.00",
                    "hl": "en",
                    "gl": "IN",
                }
            }
            try:
                if action == "like":
                    _it_post("like/like", {"context": base_ctx, "target": {"videoId": vid}}, timeout=7, use_auth=True)
                    _YTM_BROWSE_CACHE.clear()
                    return True, ""
                elif action == "dislike":
                    _it_post("like/dislike", {"context": base_ctx, "target": {"videoId": vid}}, timeout=7, use_auth=True)
                    return True, ""
                elif action == "watchlater":
                    _it_post("browse/edit_playlist", {
                        "context": base_ctx,
                        "playlistId": "WL",
                        "actions": [{"action": "ACTION_ADD_VIDEO", "addedVideoId": vid}],
                    }, timeout=7, use_auth=True)
                    _YTM_BROWSE_CACHE.clear()
                    return True, ""
                return False, "unknown_action"
            except Exception as ex:
                return False, str(ex)[:110]

        def _probe_stream_url(u, hdrs):
            try:
                ph = dict(hdrs or {})
                ph.setdefault("User-Agent", _WEB_UA)
                ph["Accept"] = "*/*"
                ph["Range"] = "bytes=0-511"
                req = urllib.request.Request(u, headers=ph)
                with urllib.request.urlopen(req, timeout=3.5, context=_SSL_CTX) as r:
                    return getattr(r, "status", 200) in (200, 206) and len(r.read(32)) > 0
            except Exception:
                return False

        _LANG_NAME_MAP = {
            "hi": "Hindi", "en": "English", "ta": "Tamil", "te": "Telugu",
            "bn": "Bengali", "mr": "Marathi", "gu": "Gujarati", "pa": "Punjabi",
            "kn": "Kannada", "ml": "Malayalam", "ur": "Urdu", "or": "Odia",
            "as": "Assamese", "bho": "Bhojpuri", "es": "Spanish", "fr": "French",
            "de": "German", "ja": "Japanese", "ko": "Korean", "pt": "Portuguese",
            "ru": "Russian", "ar": "Arabic", "id": "Indonesian", "tr": "Turkish",
            "zh": "Chinese", "ne": "Nepali", "si": "Sinhala", "vi": "Vietnamese",
            "th": "Thai", "it": "Italian",
        }
        _COMMON_CAP_CODES = set(_LANG_NAME_MAP.keys())

        def _pretty_lang_name(code):
            c = str(code or "").strip().lower()
            if not c or c == "orig":
                return "Original"
            base = c.split("-", 1)[0].split("_", 1)[0]
            if c in _LANG_NAME_MAP:
                return _LANG_NAME_MAP[c]
            if base in _LANG_NAME_MAP:
                nm = _LANG_NAME_MAP[base]
                if "-" in c:
                    reg = c.split("-", 1)[1].upper()
                    if reg and reg != "ORIG" and len(reg) <= 4:
                        return f"{nm} ({reg})"
                return nm
            return c.upper()

        def _score_audio_fmt(f, ext, fid, abr):
            note = str(f.get("format_note") or "").strip()
            note_low = note.lower()
            at = f.get("audioTrack") if isinstance(f.get("audioTrack"), dict) else {}
            at_id = str(at.get("id") or "")
            at_name = str(at.get("displayName") or "").strip()
            at_low = at_name.lower()
            xtags = str(f.get("xtags") or "").lower()
            lang_raw = str(f.get("language") or "").strip()
            if not lang_raw and at_id:
                lang_raw = at_id.split(".", 1)[0].strip()
            if not lang_raw and "lang=" in xtags:
                ml = _re.search(r"lang=([a-zA-Z0-9_-]+)", xtags)
                if ml:
                    lang_raw = ml.group(1)
            lang_code = lang_raw.lower() if lang_raw else "orig"
            lang_pref = 0
            try:
                lang_pref = int(f.get("language_preference") or 0)
            except Exception:
                lang_pref = 0
            lang_pref = max(-50, min(50, lang_pref))

            is_orig = (
                "original" in note_low
                or "original" in at_low
                or "acont=original" in xtags
                or bool(at.get("audioIsDefault") is True)
            )
            is_dub = (
                "dubbed" in note_low
                or "auto-dub" in note_low
                or "dubbed" in at_low
                or "acont=dubbed" in xtags
                or bool(at.get("isAutoDubbed") is True)
            )
            is_default = ("default" in note_low) or bool(at.get("audioIsDefault") is True)
            is_drc = ("-drc" in fid.lower()) or ("drc" in note_low) or ("drc=1" in xtags)
            is_m4a = (ext == "m4a") or ("mp4a" in str(f.get("acodec") or "").lower()) or (fid.split("-", 1)[0] == "140")

            score = 0.0
            if is_orig:
                score += 100.0
            if is_dub and not is_orig:
                score -= 80.0
            if is_default:
                score += 40.0
            score += lang_pref * 2.0
            if fid == "140" and not is_dub:
                score += 5.0
            if is_drc:
                score -= 10.0
            if is_m4a:
                score += 15.0
            score += min(float(abr or 0), 500.0) / 100.0

            if at_name:
                label = at_name
            elif lang_code != "orig":
                label = _pretty_lang_name(lang_code)
            else:
                label = "Original"

            if is_orig and "original" not in label.lower():
                label = f"{label} (Original)"
            elif is_dub and not is_orig and "dub" not in label.lower():
                label = f"{label} (Dubbed)"

            base_key = lang_code if lang_code else "orig"
            track_key = f"{base_key}_dub" if (is_dub and not is_orig) else base_key
            return score, track_key, lang_code, label, is_orig, (is_dub and not is_orig), is_drc

        def _pick_best_sub_entry(entries):
            if not isinstance(entries, list):
                return ""
            pref_order = ("json3", "vtt", "srv3", "srv1", "ttml")
            best_rank = 99
            best_u = ""
            for en in entries:
                if not isinstance(en, dict):
                    continue
                u = str(en.get("url") or "").strip()
                if not u.startswith("http"):
                    continue
                ext = str(en.get("ext") or "").lower()
                rk = pref_order.index(ext) if ext in pref_order else 50
                if rk < best_rank:
                    best_rank = rk
                    best_u = u
            return best_u

        def _extract_captions_from_ytdlp(info):
            if not isinstance(info, dict):
                return []
            out = []
            seen = set()
            def _ingest(src_map, is_auto):
                if not isinstance(src_map, dict):
                    return
                keys = list(src_map.keys())
                if is_auto and len(keys) > 25:
                    keep = []
                    for k in keys:
                        kl = str(k).lower()
                        base = kl.split("-", 1)[0].split("_", 1)[0]
                        if kl.endswith("-orig") or base in _COMMON_CAP_CODES:
                            keep.append(k)
                    keys = keep
                for k in keys:
                    kl = str(k).strip().lower()
                    if not kl or kl == "live_chat":
                        continue
                    u = _pick_best_sub_entry(src_map.get(k))
                    if not u:
                        continue
                    clean_k = kl[:-5] if kl.endswith("-orig") else kl
                    dedup_key = (clean_k, 1 if is_auto else 0)
                    if dedup_key in seen:
                        continue
                    if is_auto and (clean_k, 0) in seen:
                        continue
                    seen.add(dedup_key)
                    nm = _pretty_lang_name(clean_k)
                    lbl = f"{nm} (Auto)" if is_auto else nm
                    out.append({
                        "lang": f"{clean_k}_auto" if is_auto else clean_k,
                        "code": clean_k,
                        "label": lbl,
                        "auto": bool(is_auto),
                        "url": u,
                    })
            _ingest(info.get("subtitles"), False)
            _ingest(info.get("automatic_captions"), True)
            out.sort(key=lambda c: (1 if c["auto"] else 0, 0 if c["code"] in ("hi", "en") else 1, c["label"]))
            return out[:40]

        def _extract_captions_from_innertube(data):
            if not isinstance(data, dict):
                return []
            tracks = (((data.get("captions") or {}).get("playerCaptionsTracklistRenderer") or {}).get("captionTracks")) or []
            if not isinstance(tracks, list):
                return []
            out = []
            seen = set()
            for tr in tracks:
                if not isinstance(tr, dict):
                    continue
                bu = str(tr.get("baseUrl") or "").strip()
                if not bu.startswith("http"):
                    continue
                if "fmt=" not in bu:
                    bu = bu + ("&" if "?" in bu else "?") + "fmt=json3"
                code = str(tr.get("languageCode") or "").strip().lower() or "und"
                is_auto = (str(tr.get("kind") or "").lower() == "asr")
                dk = (code, 1 if is_auto else 0)
                if dk in seen:
                    continue
                seen.add(dk)
                raw_nm = _it_txt(tr.get("name")) or _pretty_lang_name(code)
                lbl = f"{raw_nm} (Auto)" if (is_auto and "auto" not in raw_nm.lower()) else raw_nm
                out.append({
                    "lang": f"{code}_auto" if is_auto else code,
                    "code": code,
                    "label": lbl,
                    "auto": bool(is_auto),
                    "url": bu,
                })
            out.sort(key=lambda c: (1 if c["auto"] else 0, 0 if c["code"] in ("hi", "en") else 1, c["label"]))
            return out[:40]

        def _fetch_innertube_captions_list(vid):
            try:
                payload = {
                    "context": {"client": {"clientName": "ANDROID_VR", "clientVersion": "1.61.48", "androidSdkVersion": 32, "osName": "Android", "osVersion": "12", "hl": "en", "gl": "IN"}},
                    "videoId": vid,
                    "contentCheckOk": True,
                    "racyCheckOk": True,
                }
                data = _it_post("player", payload, ua="com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip", timeout=4.5, use_auth=False)
                caps = _extract_captions_from_innertube(data)
                if caps:
                    return caps
            except Exception:
                pass
            try:
                payload2 = {
                    "context": {"client": {"clientName": "IOS", "clientVersion": "20.10.4", "deviceMake": "Apple", "deviceModel": "iPhone16,2", "osName": "iPhone", "osVersion": "21.1.2.22D82", "hl": "en", "gl": "IN"}},
                    "videoId": vid,
                    "contentCheckOk": True,
                    "racyCheckOk": True,
                }
                data2 = _it_post("player", payload2, ua="com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)", timeout=4.5, use_auth=False)
                return _extract_captions_from_innertube(data2)
            except Exception:
                return []

        def _parse_caption_body(raw_txt):
            import html as _html_mod
            txt = str(raw_txt or "").strip()
            if not txt:
                return []
            cues = []
            def _clean_t(s):
                s = _re.sub(r"<[^>]+>", " ", str(s or ""))
                s = _html_mod.unescape(_html_mod.unescape(s))
                return _re.sub(r"\s+", " ", s).strip()
            def _ts_ms(ts_s):
                ts_s = ts_s.strip().replace(",", ".")
                parts = ts_s.split(":")
                try:
                    if len(parts) == 3:
                        return int((int(parts[0]) * 3600 + int(parts[1]) * 60 + float(parts[2])) * 1000)
                    if len(parts) == 2:
                        return int((int(parts[0]) * 60 + float(parts[1])) * 1000)
                except Exception:
                    return -1
                return -1

            if txt.startswith("{"):
                try:
                    j = json.loads(txt)
                    for ev in (j.get("events") or []):
                        if not isinstance(ev, dict):
                            continue
                        segs = ev.get("segs")
                        if not isinstance(segs, list):
                            continue
                        line = _clean_t("".join(str(sg.get("utf8") or "") for sg in segs if isinstance(sg, dict)))
                        if not line:
                            continue
                        st = int(ev.get("tStartMs") or 0)
                        dur = int(ev.get("dDurationMs") or 2800)
                        if dur < 400:
                            dur = 2200
                        cues.append({"s": st, "e": st + dur, "t": line})
                except Exception:
                    cues = []
            if not cues and "-->" in txt:
                for blk in _re.split(r"\r?\n\r?\n+", txt):
                    lines = [ln.strip() for ln in blk.splitlines() if ln.strip()]
                    ts_i = next((idx_l for idx_l, ln in enumerate(lines) if "-->" in ln), -1)
                    if ts_i < 0:
                        continue
                    sp = lines[ts_i].split("-->", 1)
                    st = _ts_ms(sp[0].split()[0])
                    en = _ts_ms(sp[1].split()[0])
                    body_t = _clean_t(" ".join(lines[ts_i + 1:]))
                    if st >= 0 and en > st and body_t:
                        cues.append({"s": st, "e": en, "t": body_t})
            if not cues and "<text" in txt:
                for m in _re.finditer(r'<text[^>]*start="([0-9.]+)"(?:[^>]*dur="([0-9.]+)")?[^>]*>(.*?)</text>', txt, _re.S | _re.I):
                    st = int(float(m.group(1)) * 1000)
                    du = int(float(m.group(2) or "2.8") * 1000)
                    bt = _clean_t(m.group(3))
                    if bt:
                        cues.append({"s": st, "e": st + max(400, du), "t": bt})
            if not cues and "<p " in txt:
                for m in _re.finditer(r'<p[^>]*\bt="(\d+)"[^>]*\bd="(\d+)"[^>]*>(.*?)</p>', txt, _re.S | _re.I):
                    st = int(m.group(1))
                    du = int(m.group(2))
                    bt = _clean_t(m.group(3))
                    if bt:
                        cues.append({"s": st, "e": st + max(400, du), "t": bt})

            cues.sort(key=lambda x: x["s"])
            merged = []
            for c in cues:
                if merged and merged[-1]["t"] == c["t"] and abs(c["s"] - merged[-1]["s"]) < 600:
                    continue
                if merged and merged[-1]["e"] > c["s"]:
                    merged[-1]["e"] = max(merged[-1]["s"] + 200, c["s"] - 10)
                merged.append(c)
            return merged[:1200]

        def _fetch_captions_cues(vid, lang_req, caps_list):
            if not caps_list:
                caps_list = _fetch_innertube_captions_list(vid)
            if not caps_list:
                return [], ""
            req = str(lang_req or "").strip().lower()
            chosen = None
            if req:
                for c in caps_list:
                    if str(c.get("lang") or "").lower() == req:
                        chosen = c
                        break
                if chosen is None:
                    for c in caps_list:
                        if str(c.get("code") or "").lower() == req:
                            chosen = c
                            break
            if chosen is None:
                chosen = caps_list[0]
            cu = str(chosen.get("url") or "").strip()
            if not cu.startswith("http"):
                return [], chosen.get("label", "")
            try:
                req_obj = urllib.request.Request(
                    cu,
                    headers={"User-Agent": _WEB_UA, "Accept-Language": "en-IN,en;q=0.9"},
                )
                with urllib.request.urlopen(req_obj, timeout=8, context=_SSL_CTX) as resp:
                    raw = resp.read(2000000).decode("utf-8", "ignore")
                return _parse_caption_body(raw), chosen.get("label", "")
            except Exception:
                return [], chosen.get("label", "")

        def _build_formats_result(vid, title, dur_sec, dur_str, fmts, base_hdrs, captions=None):
            audio_by_lang = {}
            best_opus = None
            for f in fmts:
                u = str(f.get("url") or "")
                if not u.startswith("http") or ".m3u8" in u or "manifest.googlevideo.com" in u:
                    continue
                mime = str(f.get("mimeType") or "").lower()
                ac = str(f.get("acodec") or "").lower()
                vc = str(f.get("vcodec") or "").lower()
                if not ac and not vc and mime:
                    if mime.startswith("audio/"):
                        vc = "none"
                        ac = mime
                    elif mime.startswith("video/"):
                        vc = mime
                        ac = "mp4a" if ("mp4a" in mime or "opus" in mime or str(f.get("itag") or "") in ("18", "22")) else "none"
                ext = str(f.get("ext") or ("m4a" if "audio/mp4" in mime else ("webm" if "webm" in mime else ("mp4" if "video/mp4" in mime else "")))).lower()
                fid = str(f.get("format_id") or f.get("itag") or "")
                abr = float(f.get("abr") or f.get("tbr") or (float(f.get("bitrate") or 0) / 1000.0) or 0)
                sz = int(f.get("filesize") or f.get("filesize_approx") or f.get("contentLength") or (abr * dur_sec * 125 if dur_sec > 0 and abr > 0 else 0))
                fh = dict(f.get("http_headers") or base_hdrs)
                if ac and ac != "none" and (not vc or vc == "none"):
                    sc, tkey, lcode, label, is_orig, is_dub, _is_drc = _score_audio_fmt(f, ext, fid, abr)
                    prev = audio_by_lang.get(tkey)
                    if prev is None or sc > prev["_score"]:
                        audio_by_lang[tkey] = {
                            "lang": tkey,
                            "code": lcode,
                            "label": label,
                            "is_original": bool(is_orig),
                            "is_dubbed": bool(is_dub),
                            "url": u,
                            "size": sz,
                            "abr": abr,
                            "ext": ext or "m4a",
                            "format_id": fid,
                            "headers": fh,
                            "_score": sc,
                        }
                    if ext == "webm" or "opus" in ac or fid == "251":
                        if best_opus is None or sc > best_opus.get("_score", -999):
                            best_opus = {"url": u, "size": sz, "abr": abr, "format_id": fid, "headers": fh, "_score": sc}

            ranked_tracks = sorted(
                audio_by_lang.values(),
                key=lambda t: (1 if t["is_original"] else 0, 0 if not t["is_dubbed"] else -1, t["_score"]),
                reverse=True,
            )
            if ranked_tracks and not any(t["is_original"] for t in ranked_tracks):
                ranked_tracks[0]["is_original"] = True
                if "original" not in ranked_tracks[0]["label"].lower() and not ranked_tracks[0]["is_dubbed"]:
                    ranked_tracks[0]["label"] = f"{ranked_tracks[0]['label']} (Original)"

            best_audio = ranked_tracks[0] if ranked_tracks else None
            m4a_url = best_audio["url"] if best_audio else ""
            m4a_hdrs = best_audio["headers"] if best_audio else base_hdrs
            m4a_sz = best_audio["size"] if best_audio else 0
            default_lang = best_audio["lang"] if best_audio else "orig"
            opus_sz = best_opus["size"] if best_opus else 0
            mp3_sz = int(320 * dur_sec * 125) if dur_sec > 0 else (int(m4a_sz * 2.2) if m4a_sz > 0 else 0)

            by_h = {}
            by_h_vo = {}
            for f in fmts:
                u = str(f.get("url") or "")
                if not u.startswith("http") or ".m3u8" in u or "manifest.googlevideo.com" in u:
                    continue
                mime = str(f.get("mimeType") or "").lower()
                vc = str(f.get("vcodec") or "").lower()
                ac = str(f.get("acodec") or "").lower()
                if not vc and mime.startswith("video/"):
                    m_cd = _re.search(r'codecs="([^"]+)"', mime)
                    vc = m_cd.group(1) if m_cd else mime
                    ac = "mp4a" if ("," in vc or str(f.get("itag") or "") in ("18", "22")) else "none"
                if not vc or vc == "none":
                    continue
                h = int(f.get("height") or 0)
                w = int(f.get("width") or 0)
                if h < 144 or max(w, h) > 8200:
                    continue
                fps = int(round(float(f.get("fps") or 30)))
                tbr = float(f.get("tbr") or f.get("vbr") or (float(f.get("bitrate") or 0) / 1000.0) or 0)
                sz = int(f.get("filesize") or f.get("filesize_approx") or f.get("contentLength") or (tbr * dur_sec * 125 if dur_sec > 0 and tbr > 0 else 0))
                is_prog = bool(ac and ac != "none")
                is_avc = ("avc1" in vc) or ("h264" in vc)
                is_vp9 = ("vp9" in vc) or ("vp09" in vc)
                is_av1 = ("av01" in vc)
                if w > 0:
                    _ls, _ss = max(w, h), min(w, h)
                    if _ls >= 6000:
                        tier = 4320
                    elif _ls >= 3200:
                        tier = 2160
                    elif _ls >= 2200:
                        tier = 1440
                    elif _ls >= 1700:
                        tier = 1080
                    elif _ls >= 1150:
                        tier = 720
                    elif _ls >= 750 or _ss >= 420:
                        tier = 480
                    elif _ls >= 560 or _ss >= 300:
                        tier = 360
                    else:
                        tier = 240
                else:
                    tier = 4320 if h >= 3800 else (2160 if h >= 2000 else (1440 if h >= 1300 else (1080 if h >= 950 else (720 if h >= 650 else (480 if h >= 420 else (360 if h >= 300 else 240))))))
                codec_score = (6200 if tier <= 1080 else 4200) if is_avc else (5000 if is_vp9 else (3600 if is_av1 else 2500))
                score = codec_score + (1200 if (is_prog and tier <= 360) else 0) + (fps * 3) + (tbr / 100.0)
                vcodec_tag = "H.264" if is_avc else ("VP9" if is_vp9 else ("AV1" if is_av1 else "Video"))
                fps_sfx = "60" if (tier >= 720 and fps >= 48) else ""
                lbl_prefix = "8K " if tier == 4320 else ("4K " if tier == 2160 else ("2K " if tier == 1440 else ""))
                cand_v = {
                    "key": str(tier),
                    "height": tier,
                    "fps": fps,
                    "label": f"{lbl_prefix}{tier}p{fps_sfx}",
                    "vcodec": vcodec_tag,
                    "progressive": is_prog,
                    "video_url": u,
                    "audio_url": "" if is_prog else m4a_url,
                    "size": sz if is_prog else (sz + m4a_sz),
                    "headers": dict(f.get("http_headers") or base_hdrs),
                    "_score": score,
                }
                prev = by_h.get(tier)
                if prev is None or cand_v["_score"] > prev["_score"]:
                    by_h[tier] = cand_v
                if not is_prog:
                    prev_vo = by_h_vo.get(tier)
                    vo_score = codec_score + (fps * 3) + (tbr / 100.0)
                    if prev_vo is None or vo_score > prev_vo[0]:
                        by_h_vo[tier] = (vo_score, u, dict(f.get("http_headers") or base_hdrs))

            videos_list = [by_h[k] for k in sorted(by_h.keys(), reverse=True)]
            for v in videos_list:
                v.pop("_score", None)
                if v.get("progressive") and v["height"] in by_h_vo:
                    v["alt_video_url"] = by_h_vo[v["height"]][1]

            if not m4a_url and videos_list:
                for v in reversed(videos_list):
                    if v.get("progressive") and v.get("video_url"):
                        m4a_url = v["video_url"]
                        m4a_hdrs = v.get("headers") or base_hdrs
                        break

            pub_tracks = []
            for t in ranked_tracks:
                pub_tracks.append({
                    "lang": t["lang"],
                    "code": t["code"],
                    "label": t["label"],
                    "is_original": t["is_original"],
                    "is_dubbed": t["is_dubbed"],
                    "url": t["url"],
                    "size": t["size"],
                    "abr": t["abr"],
                    "ext": t["ext"],
                    "headers": t["headers"],
                })
            if not pub_tracks and m4a_url:
                pub_tracks.append({
                    "lang": "orig",
                    "code": "orig",
                    "label": "Original",
                    "is_original": True,
                    "is_dubbed": False,
                    "url": m4a_url,
                    "size": m4a_sz,
                    "abr": 0,
                    "ext": "mp4",
                    "headers": m4a_hdrs,
                })

            return {
                "ok": True,
                "title": str(title or vid),
                "duration": dur_str,
                "audio": {
                    "default_lang": default_lang,
                    "m4a_size": m4a_sz,
                    "opus_size": opus_sz,
                    "mp3_size": mp3_sz,
                    "m4a_url": m4a_url,
                    "headers": m4a_hdrs,
                },
                "audio_tracks": pub_tracks,
                "captions": list(captions or []),
                "videos": videos_list,
            }

        def _innertube_player_fast(vid, verify_probe=False):
            clients = [
                (
                    {"clientName": "ANDROID_VR", "clientVersion": "1.61.48", "androidSdkVersion": 32, "osName": "Android", "osVersion": "12", "hl": "en", "gl": "IN"},
                    "com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                ),
                (
                    {"clientName": "IOS", "clientVersion": "20.10.4", "deviceMake": "Apple", "deviceModel": "iPhone16,2", "osName": "iPhone", "osVersion": "21.1.2.22D82", "hl": "en", "gl": "IN"},
                    "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
                ),
                (
                    {"clientName": "ANDROID_MUSIC", "clientVersion": "7.29.52", "androidSdkVersion": 34, "osName": "Android", "osVersion": "14", "hl": "en", "gl": "IN"},
                    "com.google.android.apps.youtube.music/7.29.52 (Linux; U; Android 14; en_IN) gzip",
                ),
            ]

            def _try_client(idx_pair):
                idx, (cl_ctx, ua) = idx_pair
                try:
                    payload = {
                        "context": {"client": cl_ctx},
                        "videoId": vid,
                        "contentCheckOk": True,
                        "racyCheckOk": True,
                    }
                    data = _it_post("player", payload, ua=ua, timeout=3.5, use_auth=False)
                    ps = (data.get("playabilityStatus") or {}).get("status")
                    if ps != "OK":
                        return None
                    sd = data.get("streamingData") or {}
                    fmts = (sd.get("adaptiveFormats") or []) + (sd.get("formats") or [])
                    direct_fmts = [f for f in fmts if isinstance(f, dict) and str(f.get("url") or "").startswith("http")]
                    if not direct_fmts:
                        return None
                    vd = data.get("videoDetails") or {}
                    dur_sec = float(vd.get("lengthSeconds") or 0)
                    title = str(vd.get("title") or vid)
                    base_hdrs = {"User-Agent": ua}
                    res = _build_formats_result(vid, title, dur_sec, _fmt_dur(dur_sec), direct_fmts, base_hdrs, captions=_extract_captions_from_innertube(data))
                    a_u = (res.get("audio") or {}).get("m4a_url") or ""
                    if not a_u:
                        return None
                    if not verify_probe:
                        return res
                    if _probe_stream_url(a_u, base_hdrs):
                        return res
                except Exception:
                    pass
                return None

            try:
                with _cf.ThreadPoolExecutor(max_workers=3) as pex:
                    futs = [pex.submit(_try_client, ip) for ip in enumerate(clients)]
                    for fut in _cf.as_completed(futs, timeout=4.2):
                        try:
                            r_val = fut.result()
                        except Exception:
                            continue
                        if r_val:
                            return r_val
            except Exception:
                pass
            return None

        # [MYTUBE_HOOK:FORMATS_LOCK]
        import threading as _ytm_th
        _YTM_INFLIGHT_LOCKS = {}
        _YTM_INFLIGHT_GUARD = _ytm_th.Lock()
        def _extract_formats_info(vid, force=False):
            with _YTM_INFLIGHT_GUARD:
                if len(_YTM_INFLIGHT_LOCKS) > 120:
                    for _ok in [k for k, lk in list(_YTM_INFLIGHT_LOCKS.items()) if k != vid and not lk.locked()][:60]:
                        _YTM_INFLIGHT_LOCKS.pop(_ok, None)
                if len(_YTM_FMT_CACHE) > 60:
                    for _ok in list(_YTM_FMT_CACHE.keys())[:25]:
                        _YTM_FMT_CACHE.pop(_ok, None)
                if len(_YTM_URL_CACHE) > 80:
                    for _ok in list(_YTM_URL_CACHE.keys())[:30]:
                        _YTM_URL_CACHE.pop(_ok, None)
                _lk = _YTM_INFLIGHT_LOCKS.get(vid)
                if _lk is None:
                    _lk = _ytm_th.Lock()
                    _YTM_INFLIGHT_LOCKS[vid] = _lk
            with _lk:
                return _extract_formats_info_impl(vid, force=force)
        def _extract_formats_info_impl(vid, force=False):
            now = time.time()
            if not force and vid in _YTM_FMT_CACHE:
                data, exp = _YTM_FMT_CACHE[vid]
                if data and now < exp:
                    return data, ""

            it_res = None  # v27.0: skip IOS short-circuit so Video & /proxy get seek-safe android_sdkless
            if it_res:
                _YTM_FMT_CACHE[vid] = (it_res, now + 1800)
                a_obj = it_res.get("audio") or {}
                if a_obj.get("m4a_url"):
                    _YTM_URL_CACHE[vid] = (a_obj["m4a_url"], a_obj.get("headers") or {}, now + 1800)
                return it_res, ""

            import yt_dlp
            def _pick_probe_vid(vlist):
                if not vlist:
                    return None
                for _c in vlist:
                    if _c.get("height", 0) in (720, 480) and _c.get("video_url"):
                        return _c
                return vlist[-1]

            def _cache_and_ret(res_obj):
                _ts = time.time()
                _YTM_FMT_CACHE[vid] = (res_obj, _ts + 1800)
                _ao = res_obj.get("audio") or {}
                if _ao.get("m4a_url"):
                    _YTM_URL_CACHE[vid] = (_ao["m4a_url"], _ao.get("headers") or {}, _ts + 1800)
                return res_obj, ""

            t_start = time.time()
            best_unprobed = None
            last_err = ""
            for p_clients in (["android_sdkless"], ["ios", "mweb"], None):
                if best_unprobed is not None and (time.time() - t_start) > 10.0:
                    break
                yt_args = {"skip": ["hls", "dash", "translated_subs"]}
                if p_clients is not None:
                    yt_args["player_client"] = p_clients
                opts = {
                    "quiet": True,
                    "no_warnings": True,
                    "nocheckcertificate": True,
                    "geo_bypass": True,
                    "cachedir": _YTDLP_CDIR,
                    "noplaylist": True,
                    "ignore_no_formats_error": True,
                    "skip_download": True,
                    "socket_timeout": 5,
                    "retries": 0,
                    "extractor_retries": 0,
                    "extractor_args": {"youtube": yt_args},
                }
                try:
                    with yt_dlp.YoutubeDL(opts) as ydl:
                        info = ydl.extract_info(f"https://www.youtube.com/watch?v={vid}", download=False)
                    if not info:
                        continue
                    _fmts = info.get("formats") or []
                    _https_f = [
                        x for x in _fmts
                        if isinstance(x, dict)
                        and "m3u8" not in str(x.get("protocol") or "").lower()
                        and ".m3u8" not in str(x.get("url") or "").lower()
                    ]
                    if _https_f:
                        _fmts = _https_f
                    dur_sec = float(info.get("duration") or 0)
                    dur_str = str(info.get("duration_string") or _fmt_dur(dur_sec))
                    base_hdrs = dict(info.get("http_headers") or {})
                    res = _build_formats_result(vid, info.get("title") or vid, dur_sec, dur_str, _fmts, base_hdrs, captions=_extract_captions_from_ytdlp(info))
                    v_list = res.get("videos") or []
                    a_obj = res.get("audio") or {}
                    a_u = a_obj.get("m4a_url") or ""
                    a_h = a_obj.get("headers") or base_hdrs
                    if (v_list or a_u) and best_unprobed is None:
                        best_unprobed = res
                    pv = _pick_probe_vid(v_list)
                    if v_list and pv and pv.get("video_url"):
                        v_ok = _probe_stream_url(pv["video_url"], pv.get("headers") or base_hdrs)
                        a_ok = True if (pv.get("progressive") or not a_u) else _probe_stream_url(a_u, a_h)
                        if v_ok and a_ok:
                            return _cache_and_ret(res)
                        for _pc in v_list:
                            if _pc.get("progressive") and _pc.get("video_url") and _probe_stream_url(_pc["video_url"], _pc.get("headers") or base_hdrs):
                                best_unprobed = res
                                break
                    elif a_u and _probe_stream_url(a_u, a_h):
                        if best_unprobed is None:
                            best_unprobed = res
                except Exception as ex:
                    last_err = str(ex)[:110]

            _fb = _innertube_player_fast(vid, verify_probe=True)
            if _fb:
                return _cache_and_ret(_fb)
            if best_unprobed is not None:
                return best_unprobed, ""
            _fb2 = _innertube_player_fast(vid, verify_probe=False)
            if _fb2:
                return _fb2, ""
            return None, (last_err or "empty_info")

        def _resolve_stream_info(vid, force=False):
            now = time.time()
            if not force and vid in _YTM_URL_CACHE:
                u, hdrs, exp = _YTM_URL_CACHE[vid]
                if u and now < exp:
                    return u, hdrs, ""

            fmt_res, ferr = _extract_formats_info(vid, force=force)
            if fmt_res:
                a_obj = fmt_res.get("audio") or {}
                if a_obj.get("m4a_url"):
                    return a_obj["m4a_url"], a_obj.get("headers") or {}, ""

            import yt_dlp
            for clients in (["android_sdkless"], ["ios", "mweb"], ["web"]):
                try:
                    opts = {
                        "quiet": True,
                        "no_warnings": True,
                        "nocheckcertificate": True,
                        "geo_bypass": True,
                        "cachedir": _YTDLP_CDIR,
                        "noplaylist": True,
                        "ignore_no_formats_error": True,
                        "skip_download": True,
                        "socket_timeout": 10,
                        "format": "bestaudio[format_note*=original][ext=m4a]/bestaudio[format_note*=default][ext=m4a]/bestaudio[language_preference>=1][ext=m4a]/140/bestaudio[ext=m4a]/bestaudio[acodec*=mp4a]/18/bestaudio",
                        "extractor_args": {"youtube": {"player_client": clients}},
                    }
                    with yt_dlp.YoutubeDL(opts) as ydl:
                        info = ydl.extract_info(f"https://www.youtube.com/watch?v={vid}", download=False)
                    if not info:
                        continue
                    base_hdrs = dict(info.get("http_headers") or {})
                    u0 = str(info.get("url") or "")
                    if u0.startswith("http") and ".m3u8" not in u0 and _probe_stream_url(u0, base_hdrs):
                        _YTM_URL_CACHE[vid] = (u0, base_hdrs, now + 1800)
                        return u0, base_hdrs, ""
                except Exception as ex:
                    ferr = str(ex)[:110]
            return "", {}, ferr or "no_playable_audio"

        def _run_ff_prog(cmd_args, log_path, on_sec=None):
            gfb = globals().get("get_ffmpeg_bin")
            if gfb is None:
                return False, "FFmpeg unavailable"
            ffmpeg_bin, lib_dir = gfb()
            if not ffmpeg_bin:
                return False, "FFmpeg binary not found"
            env = os.environ.copy()
            if lib_dir:
                old_ld = env.get("LD_LIBRARY_PATH", "")
                env["LD_LIBRARY_PATH"] = f"{lib_dir}:{old_ld}" if old_ld else lib_dir
            try:
                with open(log_path, "wb") as lf:
                    full_cmd = [ffmpeg_bin, "-nostdin", "-loglevel", "error", "-progress", "pipe:1"] + list(cmd_args)
                    proc = _sp.Popen(full_cmd, stdout=_sp.PIPE, stderr=lf, env=env, text=True, errors="ignore")
                    if proc.stdout is not None:
                        for raw_l in proc.stdout:
                            ln = raw_l.strip()
                            if on_sec and (ln.startswith("out_time_us=") or ln.startswith("out_time_ms=")):
                                val = ln.split("=", 1)[1].strip()
                                if val.isdigit():
                                    try:
                                        on_sec(int(val) / 1000000.0)
                                    except RuntimeError as _ce:
                                        if "cancel" in str(_ce).lower():
                                            try:
                                                proc.kill()
                                                proc.wait(timeout=2)
                                            except Exception:
                                                pass
                                            raise
                                    except Exception:
                                        pass
                    proc.wait()
                err_txt = ""
                try:
                    if os.path.exists(log_path):
                        err_txt = open(log_path, "r", encoding="utf-8", errors="ignore").read()[-160:]
                        os.remove(log_path)
                except Exception:
                    pass
                return (proc.returncode == 0), err_txt
            except RuntimeError as _ce2:
                if "cancel" in str(_ce2).lower():
                    raise
                return False, str(_ce2)[:120]
            except Exception as ex:
                return False, str(ex)[:120]

        def _download_cache_audio(vid):
            cdir = os.path.join(tempfile.gettempdir(), "ytm_stream_cache")
            os.makedirs(cdir, exist_ok=True)
            try:
                files = sorted(
                    [os.path.join(cdir, fn) for fn in os.listdir(cdir)],
                    key=lambda p: os.path.getmtime(p)
                )
                for old_f in files[:-5]:
                    try:
                        os.remove(old_f)
                    except Exception:
                        pass
            except Exception:
                pass
            for fn in os.listdir(cdir):
                if fn.startswith(f"ytm_{vid}.") and os.path.getsize(os.path.join(cdir, fn)) > 8192:
                    return os.path.join(cdir, fn), ""

            import yt_dlp
            out_tpl = os.path.join(cdir, f"ytm_{vid}.%(ext)s")
            opts = {
                "quiet": True,
                "no_warnings": True,
                "noprogress": True,
                "nocheckcertificate": True,
                "geo_bypass": True,
                "cachedir": False,
                "noplaylist": True,
                "logger": SilentLogger(),
                "format": "bestaudio[format_note*=original][ext=m4a]/bestaudio[format_note*=default][ext=m4a]/bestaudio[language_preference>=1][ext=m4a]/140/bestaudio[ext=m4a]/bestaudio[acodec*=mp4a]/18/bestaudio",
                "outtmpl": out_tpl,
                "socket_timeout": 15,
            }
            try:
                with yt_dlp.YoutubeDL(opts) as ydl:
                    ydl.download([f"https://www.youtube.com/watch?v={vid}"])
                for fn in os.listdir(cdir):
                    fp = os.path.join(cdir, fn)
                    if fn.startswith(f"ytm_{vid}.") and os.path.getsize(fp) > 4096:
                        return fp, ""
                return "", "cache_empty"
            except Exception as ex:
                return "", str(ex)[:110]

        def _run_dl_job(job_id, vid, mode, fmt, q, folder, name):
            st = _YTM_DL_JOBS[job_id]
            try:
                _troot = tempfile.gettempdir()
                _now_t = time.time()
                for _dn in os.listdir(_troot):
                    if _dn.startswith("ymdl_"):
                        _dp = os.path.join(_troot, _dn)
                        if os.path.isdir(_dp) and (_now_t - os.path.getmtime(_dp)) > 7200:
                            shutil.rmtree(_dp, ignore_errors=True)
            except Exception:
                pass
            tmp_dir = os.path.join(tempfile.gettempdir(), f"ymdl_{job_id}")
            os.makedirs(tmp_dir, exist_ok=True)
            try:
                import yt_dlp
                if folder == "video" or mode == "video":
                    out_dir = "/sdcard/Download/MyTube/Video"
                elif folder == "music":
                    out_dir = "/sdcard/Download/MyTube/Music"
                else:
                    out_dir = "/sdcard/Download/MyTube/MP3"
                os.makedirs(out_dir, exist_ok=True)
                safe = _safe_fname(name, vid)
                _raw_ff = globals().get("run_ffmpeg_cmd")
                ff_fn = (lambda args: _raw_ff(args, lambda: False, os.path.join(tmp_dir, "ff.log"))) if _raw_ff is not None else None

                def _scan_ytm_media(dest_p):
                    try:
                        if ANDROID_READY and PythonActivity.mActivity is not None and dest_p and os.path.exists(dest_p):
                            autoclass("android.media.MediaScannerConnection").scanFile(
                                PythonActivity.mActivity.getApplicationContext(), [dest_p], None, None
                            )
                            try:
                                autoclass("com.clipflowapps.clipflowsaver.MediaDeleteHelper").bumpChangeVersion()
                            except Exception:
                                pass
                    except Exception:
                        pass

                def _embed_cover_art(dest_p):
                    if ff_fn is None or not os.path.exists(dest_p):
                        return
                    try:
                        cov_p = os.path.join(tmp_dir, "cover.jpg")
                        if not os.path.exists(cov_p):
                            req_t = urllib.request.Request(f"https://i.ytimg.com/vi/{vid}/hqdefault.jpg", headers={"User-Agent": _WEB_UA})
                            with urllib.request.urlopen(req_t, timeout=4, context=_SSL_CTX) as rt:
                                raw_img = rt.read()
                            if len(raw_img) > 1024:
                                open(cov_p, "wb").write(raw_img)
                        if not os.path.exists(cov_p):
                            return
                        ext_l = os.path.splitext(dest_p)[1].lower()
                        tmp_out = os.path.join(tmp_dir, "tagged" + ext_l)
                        if ext_l == ".mp3":
                            ok_t, _ = ff_fn(["-y", "-i", dest_p, "-i", cov_p, "-map", "0:a", "-map", "1:v", "-c", "copy", "-id3v2_version", "3", "-metadata:s:v", "title=Album cover", "-metadata:s:v", "comment=Cover (front)", tmp_out])
                        elif ext_l == ".m4a":
                            ok_t, _ = ff_fn(["-y", "-i", dest_p, "-i", cov_p, "-map", "0:a", "-map", "1:v", "-c", "copy", "-disposition:v:0", "attached_pic", tmp_out])
                        else:
                            return
                        if ok_t and os.path.exists(tmp_out) and os.path.getsize(tmp_out) > 4096:
                            shutil.move(tmp_out, dest_p)
                    except Exception:
                        pass

                import concurrent.futures as _cf_v25
                import ssl as _ssl_v25

                def _make_tls_ctx_v25():
                    try:
                        import certifi
                        return _ssl_v25.create_default_context(cafile=certifi.where())
                    except Exception:
                        return _ssl_v25.create_default_context()

                def _fmt_speed_v25(bps):
                    if not bps or bps <= 0:
                        return ""
                    if bps >= 1048576:
                        return f"{bps / 1048576.0:.1f} MB/s"
                    return f"{bps / 1024.0:.0f} KB/s"

                def _check_ctrl():
                    while st.get("paused"):
                        if st.get("cancelled"):
                            raise RuntimeError("Cancelled")
                        time.sleep(0.25)
                    if st.get("cancelled"):
                        raise RuntimeError("Cancelled")

                def _fast_range_dl_v25(stream_url, hdrs, out_path, on_prog, max_conns=16, chunk_bytes=4194304, timeout=20):
                    return _turbo_range_dl_v26(stream_url, hdrs, out_path, check_ctrl=_check_ctrl, on_prog=on_prog, max_conns=max_conns, timeout=timeout)

                def _turbo_prog_bridge(g, t, spd):
                    if spd > 0:
                        st["speed"] = _fmt_speed_v26(spd)
                    if t > 0:
                        st["pct"] = min(dl_max_pct, max(1, int(g * dl_max_pct / t)))

                dl_max_pct = 50 if (mode == "audio" and fmt == "mp3") else (76 if mode == "video" else 95)

                def _phook(d):
                    _check_ctrl()
                    if d.get("status") == "downloading":
                        tot = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
                        dlb = d.get("downloaded_bytes") or 0
                        spd = d.get("speed") or 0
                        if spd > 0:
                            st["speed"] = _fmt_speed_v25(spd)
                        if tot > 0:
                            st["pct"] = min(dl_max_pct, max(1, int(dlb * dl_max_pct / tot)))

                base_opts = {
                    "quiet": True,
                    "no_warnings": True,
                    "noprogress": True,
                    "nocheckcertificate": True,
                    "geo_bypass": True,
                    "cachedir": False,
                    "noplaylist": True,
                    "retries": 5,
                    "fragment_retries": 5,
                    "concurrent_fragment_downloads": 12,
                    "http_chunk_size": 10485760, "buffersize": 1048576,
                    "logger": SilentLogger(),
                    "progress_hooks": [_phook],
                    "socket_timeout": 20,
                }
                yt_url = f"https://www.youtube.com/watch?v={vid}"

                if mode == "audio":
                    if fmt == "m4a":
                        st["stage"] = "Turbo Downloading M4A..."
                        o = dict(base_opts, format="140/bestaudio[ext=m4a]/bestaudio[acodec*=mp4a]/bestaudio", outtmpl=os.path.join(tmp_dir, "src.%(ext)s"))
                        src, _ = _ytdl_turbo_single_v26(yt_dlp, o, yt_url, os.path.join(tmp_dir, "src"), check_ctrl=_check_ctrl, on_prog=_turbo_prog_bridge, max_conns=12)
                        if not src:
                            with yt_dlp.YoutubeDL(o) as ydl:
                                ydl.download([yt_url])
                            src = [os.path.join(tmp_dir, f) for f in os.listdir(tmp_dir) if f.startswith("src.") and not f.endswith(".part")][0]
                        dest = os.path.join(out_dir, f"{safe}.m4a")
                        if src.lower().endswith(".m4a") or ff_fn is None:
                            shutil.move(src, dest)
                        else:
                            st["stage"] = "Packaging M4A..."
                            st["pct"] = 97
                            ok, _ = ff_fn(["-y", "-i", src, "-vn", "-c:a", "copy", dest])
                            if not ok or not os.path.exists(dest):
                                shutil.move(src, dest)
                        _embed_cover_art(dest)
                        _scan_ytm_media(dest)
                        st.update({"pct": 100, "file": dest, "done": True})
                        return

                    elif fmt == "opus":
                        st["stage"] = "Turbo Downloading Opus..."
                        o = dict(base_opts, format="251/bestaudio[ext=webm]/bestaudio[acodec*=opus]/bestaudio", outtmpl=os.path.join(tmp_dir, "src.%(ext)s"))
                        src, _ = _ytdl_turbo_single_v26(yt_dlp, o, yt_url, os.path.join(tmp_dir, "src"), check_ctrl=_check_ctrl, on_prog=_turbo_prog_bridge, max_conns=12)
                        if not src:
                            with yt_dlp.YoutubeDL(o) as ydl:
                                ydl.download([yt_url])
                            src = [os.path.join(tmp_dir, f) for f in os.listdir(tmp_dir) if f.startswith("src.") and not f.endswith(".part")][0]
                        dest = os.path.join(out_dir, f"{safe}.opus")
                        if ff_fn is not None:
                            st["stage"] = "Packaging Opus..."
                            st["pct"] = 97
                            ok, _ = ff_fn(["-y", "-i", src, "-vn", "-c:a", "copy", dest])
                            if not ok or not os.path.exists(dest):
                                dest = os.path.join(out_dir, f"{safe}.webm")
                                shutil.move(src, dest)
                        else:
                            shutil.move(src, dest)
                        _scan_ytm_media(dest)
                        st.update({"pct": 100, "file": dest, "done": True})
                        return

                    else:
                        br = str(q) if str(q) in ("128", "192", "256", "320") else "320"
                        st["stage"] = "Turbo Downloading audio..."
                        o = dict(base_opts, format="140/bestaudio[ext=m4a]/bestaudio", outtmpl=os.path.join(tmp_dir, "src.%(ext)s"))
                        dl_info = {}
                        try:
                            _src_t, dl_info = _ytdl_turbo_single_v26(yt_dlp, o, yt_url, os.path.join(tmp_dir, "src"), check_ctrl=_check_ctrl, on_prog=_turbo_prog_bridge, max_conns=12)
                            if not _src_t:
                                with yt_dlp.YoutubeDL(o) as ydl:
                                    dl_info = ydl.extract_info(yt_url, download=True) or {}
                        except Exception as e1:
                            try:
                                o_fb = {
                                    "quiet": True,
                                    "no_warnings": True,
                                    "noprogress": True,
                                    "nocheckcertificate": True,
                                    "cachedir": False,
                                    "noplaylist": True,
                                    "logger": SilentLogger(),
                                    "socket_timeout": 20,
                                    "retries": 5,
                                    "concurrent_fragment_downloads": 12,
                                    "http_chunk_size": 10485760, "buffersize": 1048576,
                                    "progress_hooks": [_phook],
                                    "format": "140/bestaudio[ext=m4a]/bestaudio/best",
                                    "outtmpl": os.path.join(tmp_dir, "src.%(ext)s"),
                                }
                                _fb_last = None
                                for _fb_cl in (["android_sdkless"], ["ios", "mweb"], ["web"], None):
                                    for _old_s in os.listdir(tmp_dir):
                                        if _old_s.startswith("src."):
                                            try: os.remove(os.path.join(tmp_dir, _old_s))
                                            except Exception: pass
                                    _o_try = dict(o_fb)
                                    if _fb_cl is not None:
                                        _o_try["extractor_args"] = {"youtube": {"player_client": _fb_cl}}
                                    try:
                                        with yt_dlp.YoutubeDL(_o_try) as ydl_fb:
                                            ydl_fb.download([yt_url])
                                        if any(f.startswith("src.") and not f.endswith(".part") for f in os.listdir(tmp_dir)):
                                            _fb_last = None
                                            break
                                    except Exception as _fex:
                                        _fb_last = _fex
                                if _fb_last is not None:
                                    raise _fb_last
                            except Exception as e2:
                                raise RuntimeError(f"extract_info fail: {e1} | fb: {e2}")
                        dur_sec = float((dl_info or {}).get("duration") or 0)
                        _srcs = [os.path.join(tmp_dir, f) for f in os.listdir(tmp_dir) if f.startswith("src.") and not f.endswith(".part")]
                        if not _srcs: raise RuntimeError("src empty")
                        src = _srcs[0]
                        dest = os.path.join(out_dir, f"{safe}_{br}k.mp3")
                        if ff_fn is None:
                            raise RuntimeError("FFmpeg unavailable")

                        st["stage"] = f"Converting MP3 {br}k..."
                        st["pct"] = 51
                        converted = False

                        if False and dur_sec >= 240.0:
                            n_parts = 4
                            part_dur = dur_sec / n_parts
                            parts = [os.path.join(tmp_dir, f"p{i}.mp3") for i in range(n_parts)]
                            done_arr = [0.0] * n_parts
                            p_lock = threading.Lock()

                            def _enc_part(idx):
                                start_s = idx * part_dur
                                cmd = ["-y", "-ss", f"{start_s:.3f}"]
                                if idx < n_parts - 1:
                                    cmd += ["-t", f"{part_dur:.3f}"]
                                cmd += ["-i", src, "-vn", "-c:a", "libmp3lame", "-compression_level", "9", "-b:a", f"{br}k", parts[idx]]

                                def _on_s(sec_v):
                                    with p_lock:
                                        done_arr[idx] = min(part_dur, max(done_arr[idx], sec_v))
                                        st["pct"] = 51 + min(46, int(sum(done_arr) * 46.0 / max(1.0, dur_sec)))

                                ok_p, _ = _run_ff_prog(cmd, os.path.join(tmp_dir, f"p{idx}.log"), on_sec=_on_s)
                                return ok_p and os.path.exists(parts[idx]) and os.path.getsize(parts[idx]) > 1024

                            try:
                                with _cf.ThreadPoolExecutor(max_workers=n_parts) as ex:
                                    res_flags = list(ex.map(_enc_part, range(n_parts)))
                                if all(res_flags):
                                    st["stage"] = f"Finishing MP3 {br}k..."
                                    st["pct"] = 98
                                    list_p = os.path.join(tmp_dir, "concat.txt")
                                    with open(list_p, "w", encoding="utf-8") as cf:
                                        for pp in parts:
                                            cf.write(f"file '{pp}'\n")
                                    ok_j, _ = ff_fn(["-y", "-f", "concat", "-safe", "0", "-i", list_p, "-c", "copy", dest])
                                    if ok_j and os.path.exists(dest) and os.path.getsize(dest) > 4096:
                                        converted = True
                            except Exception:
                                converted = False

                        if not converted:
                            def _on_single(sec_v):
                                _check_ctrl()
                                if dur_sec > 0:
                                    st["pct"] = 51 + min(47, int(sec_v * 47.0 / dur_sec))
                            ok, err = _run_ff_prog(
                                ["-y", "-i", src, "-vn", "-c:a", "libmp3lame", "-compression_level", "9", "-b:a", f"{br}k", dest],
                                os.path.join(tmp_dir, "single.log"),
                                on_sec=_on_single
                            )
                            if not ok or not os.path.exists(dest):
                                raise RuntimeError(f"MP3 fail: {err}")

                        _embed_cover_art(dest)
                        _scan_ytm_media(dest)
                        st.update({"pct": 100, "file": dest, "done": True})
                        return

                else:
                    h_lim = int(q) if str(q).isdigit() else 720
                    dest = os.path.join(out_dir, f"{safe}_{h_lim}p.mp4")
                    if h_lim >= 1440:
                        q_tag = "8K_4320p" if h_lim >= 4320 else ("4K_2160p" if h_lim >= 2160 else f"{h_lim}p")
                        dest = os.path.join(out_dir, f"{safe}_{q_tag}.mp4")
                        st["stage"] = f"Turbo Downloading {q_tag}..."
                        _hi_done = False
                        _hi_v = os.path.join(tmp_dir, "hi_v.bin")
                        _hi_a = os.path.join(tmp_dir, "hi_a.bin")
                        try:
                            _fdata, _ = _extract_formats_info(vid, force=False)
                            _fvids = (_fdata or {}).get("videos") or []
                            _picked = next((x for x in _fvids if int(x.get("height") or 0) == h_lim), None)
                            if _picked is None:
                                _picked = next((x for x in _fvids if int(x.get("height") or 0) <= h_lim), _fvids[0] if _fvids else None)
                            if _picked and _picked.get("video_url"):
                                _vu = _picked["video_url"]
                                _vh = dict(_picked.get("headers") or {})
                                _au = _picked.get("audio_url") or ((_fdata or {}).get("audio") or {}).get("m4a_url") or ""
                                _ah = dict(_vh)
                                def _v_prog(g, t, spd):
                                    if spd > 0:
                                        st["speed"] = _fmt_speed_v25(spd)
                                    if t > 0:
                                        st["pct"] = min(68, max(1, int(g * 68 / t)))
                                _fast_range_dl_v25(_vu, _vh, _hi_v, _v_prog, max_conns=16, timeout=25)
                                if os.path.exists(_hi_v) and os.path.getsize(_hi_v) > 65536:
                                    if _au:
                                        st["stage"] = f"Downloading {q_tag} audio..."
                                        def _a_prog(g, t, spd):
                                            if spd > 0:
                                                st["speed"] = _fmt_speed_v25(spd)
                                            if t > 0:
                                                st["pct"] = 68 + min(14, int(g * 14 / t))
                                        _fast_range_dl_v25(_au, _ah, _hi_a, _a_prog, max_conns=8, timeout=20)
                                    _hi_done = os.path.exists(_hi_v) and (not _au or (os.path.exists(_hi_a) and os.path.getsize(_hi_a) > 4096))
                        except Exception:
                            _hi_done = False
                        if _hi_done:
                            if os.path.exists(_hi_a) and os.path.getsize(_hi_a) > 4096 and ff_fn is not None:
                                st["stage"] = f"Merging {q_tag} MP4..."
                                st["pct"] = 85
                                _ok_m, _ = ff_fn(["-y", "-i", _hi_v, "-i", _hi_a, "-map", "0:v:0", "-map", "1:a:0", "-c", "copy", "-movflags", "+faststart", dest])
                                if not _ok_m or not os.path.exists(dest) or os.path.getsize(dest) < 65536:
                                    _ok_m, _ = ff_fn(["-y", "-i", _hi_v, "-i", _hi_a, "-map", "0:v:0", "-map", "1:a:0", "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", dest])
                                if not _ok_m or not os.path.exists(dest) or os.path.getsize(dest) < 65536:
                                    dest = os.path.join(out_dir, f"{safe}_{q_tag}.mkv")
                                    _ok_m, _ = ff_fn(["-y", "-i", _hi_v, "-i", _hi_a, "-map", "0:v:0", "-map", "1:a:0", "-c", "copy", dest])
                                if not _ok_m or not os.path.exists(dest) or os.path.getsize(dest) < 65536:
                                    raise RuntimeError(f"{q_tag} merge failed")
                            else:
                                shutil.move(_hi_v, dest)
                            _scan_ytm_media(dest)
                            st.update({"pct": 100, "file": dest, "done": True})
                            return
                        st["stage"] = f"Downloading {q_tag} (yt-dlp)..."
                        _fmt_hi = f"bestvideo[height<={h_lim}]+bestaudio[ext=m4a]/bestvideo[height<={h_lim}]+bestaudio/best"
                        _o_hi = dict(base_opts, format=_fmt_hi, outtmpl=os.path.join(tmp_dir, "hi_yt.%(ext)s"), merge_output_format="mp4")
                        with yt_dlp.YoutubeDL(_o_hi) as _ydl_hi:
                            _ydl_hi.download([yt_url])
                        _hi_outs = [os.path.join(tmp_dir, fn) for fn in os.listdir(tmp_dir) if fn.startswith("hi_yt.") and not fn.endswith(".part")]
                        if not _hi_outs:
                            raise RuntimeError(f"{q_tag} download empty")
                        _hi_src = max(_hi_outs, key=lambda p: os.path.getsize(p))
                        if not _hi_src.lower().endswith(".mp4"):
                            dest = os.path.join(out_dir, f"{safe}_{q_tag}{os.path.splitext(_hi_src)[1]}")
                        shutil.move(_hi_src, dest)
                        _scan_ytm_media(dest)
                        st.update({"pct": 100, "file": dest, "done": True})
                        return
                    elif h_lim <= 360:
                        st["stage"] = f"Turbo Downloading {h_lim}p MP4..."
                        fmt_360 = f"best[height<={h_lim}][ext=mp4]/18/best[height<={h_lim}]" if h_lim < 360 else "18/best[height<=360][ext=mp4]/best[height<=360]"
                        o = dict(base_opts, format=fmt_360, outtmpl=os.path.join(tmp_dir, "vid.%(ext)s"))
                        src, _ = _ytdl_turbo_single_v26(yt_dlp, o, yt_url, os.path.join(tmp_dir, "vid"), check_ctrl=_check_ctrl, on_prog=_turbo_prog_bridge, max_conns=16)
                        if not src:
                            with yt_dlp.YoutubeDL(o) as ydl:
                                ydl.download([yt_url])
                            src = [os.path.join(tmp_dir, f) for f in os.listdir(tmp_dir) if f.startswith("vid.") and not f.endswith(".part")][0]
                        _atomic_move_media_v225(src, dest)
                        st.update({"pct": 100, "file": dest, "done": True})
                        return

                    st["stage"] = f"Turbo Downloading {h_lim}p..."
                    v_fmt = f"bestvideo[height<={h_lim}][vcodec^=avc1]/bestvideo[height<={h_lim}][ext=mp4]/bestvideo[height<={h_lim}]"
                    a_fmt = "140/bestaudio[ext=m4a]/bestaudio"
                    v_f = None
                    a_f = None

                    _prog_lock = threading.Lock()
                    _va_got = [0, 0]
                    _va_tot = [0, 0]
                    _va_spd = [0.0, 0.0]

                    def _upd_va(idx_s, g, t, spd):
                        with _prog_lock:
                            _va_got[idx_s] = g
                            _va_tot[idx_s] = t
                            _va_spd[idx_s] = spd
                            gt = _va_got[0] + _va_got[1]
                            tt = _va_tot[0] + _va_tot[1]
                            if tt > 0:
                                st["pct"] = min(92, max(1, int(gt * 92 / tt)))
                            sp_sum = _va_spd[0] + _va_spd[1]
                            if sp_sum > 0:
                                st["speed"] = _fmt_speed_v25(sp_sum)

                    try:
                        _meta_opts = dict(base_opts, progress_hooks=[], format=f"{v_fmt}+{a_fmt}")
                        with yt_dlp.YoutubeDL(_meta_opts) as ydl_m:
                            _info_m = ydl_m.extract_info(yt_url, download=False) or {}
                        _rfs = _info_m.get("requested_formats") or []
                        if len(_rfs) >= 2:
                            _rf_v, _rf_a = _rfs[0], _rfs[1]
                            _u_v, _h_v = _rf_v.get("url"), (_rf_v.get("http_headers") or _info_m.get("http_headers") or {})
                            _u_a, _h_a = _rf_a.get("url"), (_rf_a.get("http_headers") or _info_m.get("http_headers") or {})
                            _ext_v = _rf_v.get("ext") or "mp4"
                            _ext_a = _rf_a.get("ext") or "m4a"
                            _dst_v = os.path.join(tmp_dir, f"v.{_ext_v}")
                            _dst_a = os.path.join(tmp_dir, f"a.{_ext_a}")
                            if _u_v and _u_a:
                                with _cf_v25.ThreadPoolExecutor(max_workers=2) as _ex_va:
                                    _fv = _ex_va.submit(_fast_range_dl_v25, _u_v, _h_v, _dst_v, lambda g, t, s: _upd_va(0, g, t, s), 12)
                                    _fa = _ex_va.submit(_fast_range_dl_v25, _u_a, _h_a, _dst_a, lambda g, t, s: _upd_va(1, g, t, s), 6)
                                    _ok_v = _fv.result()
                                    _ok_a = _fa.result()
                                if _ok_v and os.path.exists(_dst_v):
                                    v_f = _dst_v
                                if _ok_a and os.path.exists(_dst_a):
                                    a_f = _dst_a
                    except Exception as _ex_fast:
                        if str(_ex_fast) == "Cancelled":
                            raise

                    if not v_f or not a_f:
                        _check_ctrl()
                        def _dl_v_fb():
                            if v_f:
                                return v_f
                            ov = dict(base_opts, format=v_fmt, outtmpl=os.path.join(tmp_dir, "v.%(ext)s"))
                            with yt_dlp.YoutubeDL(ov) as ydl:
                                ydl.download([yt_url])
                            return [os.path.join(tmp_dir, f) for f in os.listdir(tmp_dir) if f.startswith("v.") and not f.endswith(".part")][0]
                        def _dl_a_fb():
                            if a_f:
                                return a_f
                            oa = dict(base_opts, progress_hooks=[lambda d: _check_ctrl()], format=a_fmt, outtmpl=os.path.join(tmp_dir, "a.%(ext)s"))
                            with yt_dlp.YoutubeDL(oa) as ydl:
                                ydl.download([yt_url])
                            return [os.path.join(tmp_dir, f) for f in os.listdir(tmp_dir) if f.startswith("a.") and not f.endswith(".part")][0]
                        try:
                            with _cf_v25.ThreadPoolExecutor(max_workers=2) as _ex_fb:
                                _fv_fb = _ex_fb.submit(_dl_v_fb)
                                _fa_fb = _ex_fb.submit(_dl_a_fb)
                                v_f = _fv_fb.result()
                                a_f = _fa_fb.result()
                        except Exception as e:
                            raise RuntimeError(f"download fail: {e}")

                    if ff_fn is None:
                        raise RuntimeError("FFmpeg unavailable")
                    st["stage"] = "Fast muxing MP4..."
                    st["pct"] = 95
                    tmp_mux = os.path.join(tmp_dir, "muxed.mp4")
                    try:
                        _in_sz = (os.path.getsize(v_f) if os.path.exists(v_f) else 0) + (os.path.getsize(a_f) if os.path.exists(a_f) else 0)
                    except Exception:
                        _in_sz = 0
                    _fs_flags = ["-movflags", "+faststart"] if _in_sz <= (250 * 1024 * 1024) else []
                    ok, err = ff_fn(["-y", "-i", v_f, "-i", a_f, "-map", "0:v:0", "-map", "1:a:0", "-c", "copy", "-shortest"] + _fs_flags + [tmp_mux])
                    if (not ok) or (not _mp4_has_moov_atom(tmp_mux)):
                        try:
                            if os.path.exists(tmp_mux): os.remove(tmp_mux)
                        except Exception: pass
                        ok, err = ff_fn(["-y", "-i", v_f, "-i", a_f, "-map", "0:v:0", "-map", "1:a:0", "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-shortest"] + _fs_flags + [tmp_mux])
                    if (not ok) or (not _mp4_has_moov_atom(tmp_mux)):
                        try:
                            if os.path.exists(tmp_mux): os.remove(tmp_mux)
                        except Exception: pass
                        raise RuntimeError(f"Mux fail (invalid MP4): {err}")
                    st["stage"] = "Saving MP4..."
                    st["pct"] = 98
                    _atomic_move_media_v225(tmp_mux, dest)
                    st.update({"pct": 100, "file": dest, "done": True})
            except Exception as ex:
                st.update({"err": str(ex)[:140], "done": True})
            finally:
                try:
                    shutil.rmtree(tmp_dir, ignore_errors=True)
                except Exception:
                    pass

        def _do_fast_search(q, refresh=False, rev=0):
            sk = q.lower().strip()
            seen_set = _get_seen_pool(sk)["set"]
            if not refresh and rev == 0:
                sc = _YTM_SEARCH_CACHE.get(sk)
                if sc and time.time() < sc[2]:
                    return sc[0], sc[1]

            items = []
            tok = ""
            web_ctx = {
                "client": {
                    "clientName": "WEB",
                    "clientVersion": "2.20250116.11.00",
                    "hl": "en",
                    "gl": "IN",
                }
            }

            if not (refresh or rev > 0):
                try:
                    items, tok = _innertube_search_ex(q, limit=28)
                    if tok:
                        _YTM_SEARCH_CONT[sk] = tok
                except Exception:
                    items = []
            else:
                local_seen = set(seen_set)
                saved_stok = _YTM_SEARCH_CONT.get(sk, "")
                m1 = _REFRESH_MODS[rev % len(_REFRESH_MODS)]
                m2 = _REFRESH_MODS[(rev + 5) % len(_REFRESH_MODS)]
                q1 = f"{q} {m1}".strip() if m1 else q
                q2 = f"{q} {m2}".strip() if m2 else f"{q} latest mix"

                def _s_cont():
                    if not saved_stok:
                        return [], ""
                    try:
                        d_sc = _it_post("search", {"context": web_ctx, "continuation": saved_stok}, timeout=7, use_auth=bool(_YTM_AUTH_COOKIE))
                        return _extract_videos_from_tree(d_sc, limit=30, skip_ids=local_seen), _extract_cont_token(d_sc)
                    except Exception:
                        return [], ""

                def _s_var(qv):
                    try:
                        return _innertube_search_ex(qv, limit=30, skip_ids=local_seen)
                    except Exception:
                        return [], ""

                def _s_rel(svid):
                    try:
                        return _innertube_related(svid, limit=24, skip_ids=local_seen), ""
                    except Exception:
                        return [], ""

                seeds = _pick_seed_vids(sk, count=2)
                with _cf.ThreadPoolExecutor(max_workers=4) as sex:
                    futs = [sex.submit(_s_cont), sex.submit(_s_var, q1), sex.submit(_s_var, q2)]
                    for sv in seeds:
                        futs.append(sex.submit(_s_rel, sv))
                    for idx_f, fut in enumerate(futs):
                        got, ntok = fut.result()
                        if idx_f == 0:
                            if ntok:
                                _YTM_SEARCH_CONT[sk] = ntok
                                tok = ntok
                            elif saved_stok:
                                _YTM_SEARCH_CONT.pop(sk, None)
                        elif ntok and not tok:
                            _YTM_SEARCH_CONT[sk] = ntok
                            tok = ntok
                        for it in got:
                            if it["id"] not in local_seen:
                                local_seen.add(it["id"])
                                items.append(it)

                # Guarantee at least 24 brand-new unseen videos
                if len(items) < 24:
                    m3 = _REFRESH_MODS[(rev + 11) % len(_REFRESH_MODS)] or "superhit jukebox"
                    recent_skip = set(_get_seen_pool(sk)["order"][-35:]) | {x["id"] for x in items}
                    try:
                        extra_s, extra_tok = _innertube_search_ex(f"{q} {m3}".strip(), limit=32, skip_ids=recent_skip)
                        for it in extra_s:
                            if it["id"] not in recent_skip:
                                recent_skip.add(it["id"])
                                items.append(it)
                        if extra_tok and not tok:
                            tok = extra_tok
                    except Exception:
                        pass

            if len(items) < 3 and not (refresh or rev > 0):
                try:
                    import yt_dlp
                    opts = {
                        "quiet": True,
                        "no_warnings": True,
                        "nocheckcertificate": True,
                        "geo_bypass": True,
                        "cachedir": _YTDLP_CDIR,
                        "extract_flat": "in_playlist",
                        "skip_download": True,
                        "socket_timeout": 12,
                    }
                    with yt_dlp.YoutubeDL(opts) as ydl:
                        info = ydl.extract_info(f"ytsearch25:{q}", download=False)
                    for ent in (info or {}).get("entries") or []:
                        if not ent:
                            continue
                        vid = str(ent.get("id") or "")
                        if len(vid) != 11:
                            continue
                        title = str(ent.get("title") or "").strip()
                        artist = str(ent.get("uploader") or ent.get("channel") or "YouTube Music").strip()
                        dur = str(ent.get("duration_string") or _fmt_dur(ent.get("duration"))).strip()
                        vc = ent.get("view_count")
                        views = f"{int(vc):,} views" if isinstance(vc, (int, float)) and vc > 0 else ""
                        if title:
                            items.append({
                                "id": vid,
                                "title": title,
                                "artist": artist,
                                "duration": dur or "3:30",
                                "views": views,
                                "thumb": f"https://i.ytimg.com/vi/{vid}/mqdefault.jpg",
                            })
                except Exception:
                    pass

            _record_seen_items(sk, items)
            cid = _store_cont("search", tok, bool(_YTM_AUTH_COOKIE), q, seen_set)
            if items:
                _YTM_SEARCH_CACHE[sk] = (items, cid, time.time() + 600)
                _prewarm_vids([it["id"] for it in items[:5]])
            return items, cid

        def _reply_json(conn, code, obj):
            try:
                raw = json.dumps(obj, ensure_ascii=False).encode("utf-8")
                reason = _STATUS_TXT.get(code, "OK")
                hdr = (
                    f"HTTP/1.1 {code} {reason}\r\n"
                    f"Content-Type: application/json; charset=utf-8\r\n"
                    f"Content-Length: {len(raw)}\r\n"
                    f"Connection: close\r\n\r\n"
                ).encode("ascii")
                conn.sendall(hdr + raw)
            except Exception:
                pass

        def _reply_empty(conn, code):
            try:
                reason = _STATUS_TXT.get(code, "Error")
                hdr = (
                    f"HTTP/1.1 {code} {reason}\r\n"
                    f"Content-Length: 0\r\n"
                    f"Connection: close\r\n\r\n"
                ).encode("ascii")
                conn.sendall(hdr)
            except Exception:
                pass

        def _handle_conn(conn):
            global _YTM_AUTH_COOKIE, _YTM_AUTH_NAME
            try:
                conn.settimeout(30.0)
                buf = b""
                while b"\r\n\r\n" not in buf and len(buf) < 16384:
                    chunk = conn.recv(4096)
                    if not chunk:
                        break
                    buf += chunk
                head_bytes, _, body_bytes = buf.partition(b"\r\n\r\n")
                head_txt = head_bytes.decode("utf-8", "ignore")
                lines = head_txt.split("\r\n")
                parts = lines[0].split(" ")
                if len(parts) < 2:
                    return _reply_empty(conn, 400)
                method = parts[0].upper()
                parsed = urllib.parse.urlparse(parts[1])
                qs = urllib.parse.parse_qs(parsed.query)

                in_hdrs = {}
                for ln in lines[1:]:
                    if ":" in ln:
                        k, v = ln.split(":", 1)
                        in_hdrs[k.strip().lower()] = v.strip()

                _req_tok = (in_hdrs.get("x-mt-token") or (qs.get("tok", [""])[0] or "")).strip()
                if _YTM_BRIDGE_TOKEN and not hmac.compare_digest(_req_tok, _YTM_BRIDGE_TOKEN):
                    return _reply_empty(conn, 403)

                clen_in = int(in_hdrs.get("content-length") or 0) if str(in_hdrs.get("content-length") or "").isdigit() else 0
                if method == "POST" and 0 < clen_in < 131072:
                    while len(body_bytes) < clen_in:
                        chunk = conn.recv(min(8192, clen_in - len(body_bytes)))
                        if not chunk:
                            break
                        body_bytes += chunk

                if parsed.path == "/prewarm":
                    raw_ids = (qs.get("ids", [""])[0] or "").strip()
                    vlist = [v.strip() for v in raw_ids.split(",") if len(v.strip()) == 11]
                    if vlist:
                        _prewarm_vids(vlist[:6])
                    return _reply_json(conn, 200, {"ok": True, "count": len(vlist[:6])})

                elif parsed.path == "/more":
                    cid = (qs.get("cid", [""])[0] or "").strip()
                    last_id = (qs.get("last_id", [""])[0] or "").strip()
                    seed_q = (qs.get("q", [""])[0] or "").strip()
                    items, new_cid = _load_more_items(cid, last_id, seed_q)
                    items = _diversify_music_items_v186(items, query=seed_q, max_per_artist=1, limit=24)
                    if len(items) < 8:
                        try:
                            extra_m, _ = _fetch_multi_diverse_v186(rev=int(time.time()) % 97, n_pools=2, limit=18)
                            items = _diversify_music_items_v186(items + extra_m, query="", max_per_artist=1, allow_mix=False, limit=24)
                        except Exception:
                            pass
                    return _reply_json(conn, 200, {"ok": True, "items": items, "cid": new_cid})

                elif parsed.path == "/yt_auth":
                    if method == "POST":
                        try:
                            jb = json.loads(body_bytes.decode("utf-8", "ignore") or "{}")
                        except Exception:
                            jb = {}
                        ck = str(jb.get("cookie") or "").strip()
                        _YTM_AUTH_COOKIE = ck
                        _YTM_BROWSE_CACHE.clear()
                        _YTM_BROWSE_CONT.clear()
                        _YTM_SEARCH_CACHE.clear()
                        _YTM_SEARCH_CONT.clear()
                        _YTM_SEEN_IDS.clear()
                        if ck:
                            _YTM_AUTH_NAME = _fetch_account_name()
                            _save_yt_auth_secure(_YTM_AUTH_COOKIE, _YTM_AUTH_NAME)
                            return _reply_json(conn, 200, {"ok": True, "signed_in": True, "name": _YTM_AUTH_NAME})
                        else:
                            _YTM_AUTH_NAME = ""
                            _save_yt_auth_secure("", "")
                            return _reply_json(conn, 200, {"ok": True, "signed_in": False, "name": ""})
                    return _reply_json(conn, 200, {"ok": True, "signed_in": bool(_YTM_AUTH_COOKIE), "name": _YTM_AUTH_NAME})

                elif parsed.path == "/yt_browse":
                    btype = (qs.get("type", ["home"])[0] or "home").strip().lower()
                    force = (qs.get("force", ["0"])[0] == "1")
                    rev_s = (qs.get("rev", ["0"])[0] or "0").strip()
                    rev = int(rev_s) if rev_s.isdigit() else 0
                    items, cid, err = _innertube_browse_ex(btype, force=force, rev=rev)
                    if btype == "home" and items:
                        items = _diversify_music_items_v186(items, query="", max_per_artist=1, allow_mix=False, limit=30)
                        if len(items) < 12:
                            try:
                                extra_h, _ = _fetch_multi_diverse_v186(rev=rev + 1, n_pools=3, limit=24)
                                items = _diversify_music_items_v186(items + extra_h, query="", max_per_artist=1, allow_mix=False, limit=30)
                            except Exception:
                                pass
                    return _reply_json(conn, 200, {"ok": (err == ""), "items": items, "cid": cid, "err": err, "signed_in": bool(_YTM_AUTH_COOKIE)})

                elif parsed.path == "/yt_action":
                    if method == "POST":
                        try:
                            jb = json.loads(body_bytes.decode("utf-8", "ignore") or "{}")
                        except Exception:
                            jb = {}
                        act_k = str(jb.get("action") or "").strip().lower()
                        vid = str(jb.get("id") or "").strip()
                    else:
                        act_k = (qs.get("action", [""])[0] or "").strip().lower()
                        vid = (qs.get("id", [""])[0] or "").strip()
                    if len(vid) != 11:
                        return _reply_json(conn, 400, {"ok": False, "err": "bad_id"})
                    ok, err = _innertube_action(act_k, vid)
                    return _reply_json(conn, 200 if ok else 400, {"ok": ok, "err": err})

                elif parsed.path == "/playlist_thumbs":
                    try:
                        jb = json.loads(body_bytes.decode("utf-8", "ignore") or "{}")
                    except Exception:
                        jb = {}
                    req_items = jb.get("items") or []
                    cache_file = os.path.join(_YTDLP_CDIR, "pl_thumbs_v135.json")
                    disk_map = {}
                    try:
                        if os.path.exists(cache_file):
                            disk_map = json.loads(open(cache_file, "r", encoding="utf-8").read())
                    except Exception:
                        disk_map = {}

                    out_thumbs = {}
                    out_pids = {}
                    used_urls = set()
                    for _k, _v in disk_map.items():
                        if isinstance(_v, dict) and _v.get("thumb"):
                            used_urls.add(str(_v["thumb"]))

                    todo = []
                    for row in req_items[:16]:
                        if not isinstance(row, dict):
                            continue
                        t_key = str(row.get("title") or "").strip()
                        q_val = str(row.get("q") or t_key).strip()
                        if not t_key:
                            continue
                        cached_ent = disk_map.get(t_key)
                        if isinstance(cached_ent, dict) and cached_ent.get("thumb"):
                            out_thumbs[t_key] = str(cached_ent["thumb"])
                            if cached_ent.get("pid"):
                                out_pids[t_key] = str(cached_ent["pid"])
                        else:
                            todo.append((t_key, q_val))

                    def _norm_thumb_url(u):
                        u = str(u or "").strip()
                        if not u:
                            return ""
                        if u.startswith("//"):
                            u = "https:" + u
                        if not u.startswith("http"):
                            return ""
                        if "s.ytimg.com" in u or "gstatic.com" in u:
                            return ""
                        if "googleusercontent.com" in u or "ggpht.com" in u:
                            u = _re.sub(r"=w\d+-h\d+", "=w300-h300", u)
                            u = _re.sub(r"=s\d+", "=s300", u)
                        return u

                    def _resolve_one_pl(pair):
                        tk_name, qv = pair
                        pid_found = ""
                        cands = []
                        seen_c = set()

                        def _add_c(url_s):
                            nu = _norm_thumb_url(url_s)
                            if nu and nu not in seen_c:
                                seen_c.add(nu)
                                cands.append(nu)

                        # 1. Primary: Official YouTube Music WEB_REMIX search (gets exact official playlist covers!)
                        try:
                            ym_payload = {
                                "context": {
                                    "client": {
                                        "clientName": "WEB_REMIX",
                                        "clientVersion": "1.20250116.11.00",
                                        "hl": "en",
                                        "gl": "IN",
                                    }
                                },
                                "query": tk_name,
                            }
                            ym_req = urllib.request.Request(
                                "https://music.youtube.com/youtubei/v1/search?prettyPrint=false",
                                data=json.dumps(ym_payload).encode("utf-8"),
                                headers={
                                    "Content-Type": "application/json",
                                    "User-Agent": _WEB_UA,
                                    "Origin": "https://music.youtube.com",
                                    "Referer": "https://music.youtube.com/",
                                    "Accept-Language": "en-IN,en;q=0.9",
                                },
                                method="POST",
                            )
                            with urllib.request.urlopen(ym_req, timeout=5, context=_SSL_CTX) as ym_r:
                                ymd = json.loads(ym_r.read().decode("utf-8", "ignore"))

                            pid_box = [""]
                            def _walk_ym(node):
                                if len(cands) >= 8:
                                    return
                                if isinstance(node, dict):
                                    if not pid_box[0]:
                                        be = node.get("browseEndpoint")
                                        if isinstance(be, dict):
                                            bid = str(be.get("browseId") or "")
                                            if bid.startswith(("VLRDCLAK", "VLPL", "VLOLAK")):
                                                pid_box[0] = bid[2:]
                                        wpe = node.get("watchPlaylistEndpoint")
                                        if isinstance(wpe, dict):
                                            plx = str(wpe.get("playlistId") or "")
                                            if plx.startswith(("RDCLAK", "PL", "OLAK")):
                                                pid_box[0] = plx
                                    mtr = node.get("musicThumbnailRenderer")
                                    if isinstance(mtr, dict):
                                        ths = (mtr.get("thumbnail") or {}).get("thumbnails") or []
                                        if ths and isinstance(ths[-1], dict):
                                            _add_c(ths[-1].get("url"))
                                    for v in node.values():
                                        if isinstance(v, (dict, list)):
                                            _walk_ym(v)
                                elif isinstance(node, list):
                                    for x in node:
                                        if isinstance(x, (dict, list)):
                                            _walk_ym(x)
                            _walk_ym(ymd)
                            pid_found = pid_box[0]
                        except Exception:
                            pass

                        # 2. Fallback: Clean language/category YouTube video search (avoids duplicate global chart cover)
                        if len(cands) < 3:
                            try:
                                clean_q = _re.sub(r"(?i)\b(top\s*100|music\s*videos|youtube\s*music|charts|playlist)\b", " ", qv)
                                clean_q = _re.sub(r"\s+", " ", clean_q).strip()
                                if len(clean_q) < 4:
                                    clean_q = tk_name
                                s_items, _ = _innertube_search_ex(f"{clean_q} hit song video", limit=6)
                                for sit in s_items:
                                    if sit.get("id"):
                                        _add_c(f"https://i.ytimg.com/vi/{sit['id']}/hqdefault.jpg")
                            except Exception:
                                pass

                        return tk_name, pid_found, cands

                    if todo:
                        try:
                            with _cf.ThreadPoolExecutor(max_workers=8) as pex:
                                for tk_n, pid_f, cand_list in pex.map(_resolve_one_pl, todo):
                                    chosen = ""
                                    for cu in cand_list:
                                        if cu not in used_urls:
                                            chosen = cu
                                            break
                                    if not chosen and cand_list:
                                        chosen = cand_list[0]
                                    if chosen:
                                        used_urls.add(chosen)
                                        out_thumbs[tk_n] = chosen
                                        if pid_f:
                                            out_pids[tk_n] = pid_f
                                        disk_map[tk_n] = {"thumb": chosen, "pid": pid_f}
                            open(cache_file, "w", encoding="utf-8").write(json.dumps(disk_map, ensure_ascii=False))
                        except Exception:
                            pass
                    return _reply_json(conn, 200, {"ok": True, "thumbs": out_thumbs, "pids": out_pids})

                elif parsed.path == "/playlist_search":
                    q = (qs.get("q", [""])[0] or "").strip()
                    if not q:
                        return _reply_json(conn, 400, {"ok": False, "err": "empty_query"})
                    pl_id = ""
                    pl_thumb = ""
                    try:
                        payload = {
                            "context": {
                                "client": {
                                    "clientName": "WEB",
                                    "clientVersion": "2.20250116.11.00",
                                    "hl": "en",
                                    "gl": "IN",
                                }
                            },
                            "query": f"{q} YouTube Music playlist",
                            "params": "EgIQAw==",
                        }
                        pdata = _it_post("search", payload, timeout=6, use_auth=False)
                        found_pl = ["", ""]
                        def _walk_pl(node):
                            if found_pl[0]:
                                return
                            if isinstance(node, dict):
                                pr = node.get("playlistRenderer")
                                if isinstance(pr, dict) and pr.get("playlistId"):
                                    found_pl[0] = str(pr.get("playlistId") or "")
                                    thumbs = ((pr.get("thumbnailRenderer") or {}).get("playlistVideoThumbnailRenderer") or {}).get("thumbnail", {}).get("thumbnails") or (pr.get("thumbnails") or [{}])[0].get("thumbnails") or []
                                    if thumbs and isinstance(thumbs[-1], dict):
                                        found_pl[1] = str(thumbs[-1].get("url") or "")
                                    return
                                lv = node.get("lockupViewModel")
                                if isinstance(lv, dict) and "PLAYLIST" in str(lv.get("contentType") or ""):
                                    cid = str(lv.get("contentId") or "")
                                    if cid.startswith(("PL", "RDCLAK", "OLAK")):
                                        found_pl[0] = cid
                                        return
                                for v in node.values():
                                    if isinstance(v, (dict, list)):
                                        _walk_pl(v)
                            elif isinstance(node, list):
                                for x in node:
                                    if isinstance(x, (dict, list)):
                                        _walk_pl(x)
                        _walk_pl(pdata)
                        pl_id, pl_thumb = found_pl[0], found_pl[1]
                    except Exception:
                        pass
                    if not pl_thumb:
                        s_items, _ = _do_fast_search(q)
                        if s_items:
                            pl_thumb = f"https://i.ytimg.com/vi/{s_items[0]['id']}/hqdefault.jpg"
                    return _reply_json(conn, 200, {"ok": True, "playlistId": pl_id, "thumb": pl_thumb})

                elif parsed.path == "/playlist_tracks":
                    pid = (qs.get("list", [""])[0] or "").strip()
                    q = (qs.get("q", [""])[0] or "").strip()
                    items = []
                    if pid:
                        try:
                            bid = pid if pid.startswith("VL") else f"VL{pid}"
                            payload = {
                                "context": {
                                    "client": {
                                        "clientName": "WEB",
                                        "clientVersion": "2.20250116.11.00",
                                        "hl": "en",
                                        "gl": "IN",
                                    }
                                },
                                "browseId": bid,
                            }
                            bdata = _it_post("browse", payload, timeout=8, use_auth=bool(_YTM_AUTH_COOKIE))
                            items = _extract_videos_from_tree(bdata, limit=60)
                        except Exception:
                            items = []
                    if len(items) < 5 and q:
                        s_items, _ = _do_fast_search(q)
                        seen = {x["id"] for x in items}
                        for it in s_items:
                            if it["id"] not in seen:
                                seen.add(it["id"])
                                items.append(it)
                    if items:
                        _prewarm_vids([it["id"] for it in items[:4]])
                    return _reply_json(conn, 200, {"ok": True, "items": items})

                elif parsed.path == "/suggest":
                    q = (qs.get("q", [""])[0] or "").strip()
                    if not q:
                        return _reply_json(conn, 200, {"ok": True, "items": []})
                    sugs = _fetch_yt_suggestions_v186(q)
                    return _reply_json(conn, 200, {"ok": True, "items": sugs})

                elif parsed.path == "/search":
                    q = (qs.get("q", [""])[0] or "").strip()
                    if not q:
                        return _reply_json(conn, 400, {"ok": False, "err": "empty_query"})
                    ref = (qs.get("refresh", ["0"])[0] == "1")
                    rev_s = (qs.get("rev", ["0"])[0] or "0").strip()
                    rev = int(rev_s) if rev_s.isdigit() else 0
                    ql_s = q.lower().strip()
                    if ql_s in ("fresh hindi bollywood punjabi official video song", "best indian soulful hit official song"):
                        sc_d = _YTM_SEARCH_CACHE.get(ql_s)
                        if not ref and rev == 0 and sc_d and time.time() < sc_d[2]:
                            items, cid = sc_d[0], sc_d[1]
                        else:
                            items, tok_d = _fetch_multi_diverse_v186(rev=(rev + (1 if ref else 0)), n_pools=4, limit=30)
                            cid = ""
                            if items:
                                cid = f"div_{int(time.time() * 1000)}"
                                _YTM_CONT_CACHE[cid] = {"ep": "search", "token": tok_d, "seen": {x["id"] for x in items}, "seed_q": "", "auth": False}
                                _YTM_SEARCH_CACHE[ql_s] = (items, cid, time.time() + 180)
                        return _reply_json(conn, 200, {"ok": True, "items": items, "cid": cid})
                    items, cid = _do_fast_search(q, refresh=ref, rev=rev)
                    items = _diversify_music_items_v186(items, query=q, max_per_artist=2, limit=28)
                    if 1 <= len(items) < 12:
                        try:
                            rel_top = _innertube_related(items[0]["id"], limit=24, skip_ids={x["id"] for x in items})
                            rel_div = _diversify_music_items_v186(
                                rel_top, query="", max_per_artist=1, allow_mix=False,
                                seed_title=items[0].get("title", ""), seed_artist=items[0].get("artist", ""), limit=18
                            )
                            items = _diversify_music_items_v186(items + rel_div, query=q, max_per_artist=2, limit=26)
                        except Exception:
                            pass
                    return _reply_json(conn, 200, {"ok": True, "items": items, "cid": cid})

                elif parsed.path == "/related":
                    vid = (qs.get("id", [""])[0] or "").strip()
                    hint = (qs.get("q", [""])[0] or "").strip()
                    cur_t = (qs.get("t", [""])[0] or "").strip()
                    if len(vid) != 11:
                        return _reply_json(conn, 400, {"ok": False, "err": "bad_id"})
                    rkey = f"v25_radio:{vid}:{cur_t.lower()[:24]}"
                    rc = _YTM_REL_CACHE.get(rkey)
                    if rc and time.time() < rc[1]:
                        return _reply_json(conn, 200, {"ok": True, "items": rc[0]})
                    rel_raw = []
                    try:
                        rel_raw = _innertube_related(vid, 38) or []
                    except Exception:
                        rel_raw = []

                    mood_q = _detect_song_mood_v25(cur_t, hint)
                    seed_l = f"{cur_t} {hint}".lower()
                    allow_long_seed = any(k in seed_l for k in ("qawwali", "bhajan", "classical", "raag", "katha", "upanishad", "upnishad", "satsang", "pravachan", "hanuman", "sunderkand", "aarti", "ghazal", "mashup", "jukebox", "lofi"))
                    allow_mix_seed = any(k in seed_l for k in ("mashup", "jukebox", "nonstop", "non-stop", "medley", "lofi"))

                    seed_pk, seed_ts = _song_sig_v186(cur_t) if cur_t else ("", set())
                    items = []
                    seen_ids = {vid}
                    seen_sigs = [(seed_pk, seed_ts)] if seed_pk else []
                    artist_cnt = {}

                    def _absorb_radio(cand_list):
                        for it in cand_list:
                            if not isinstance(it, dict):
                                continue
                            cvid = str(it.get("id") or "").strip()
                            ctitle = str(it.get("title") or "").strip()
                            cartist = str(it.get("artist") or "YouTube Music").strip()
                            cdur = str(it.get("duration") or "").strip()
                            if len(cvid) != 11 or not ctitle or cvid in seen_ids:
                                continue
                            ctl = ctitle.lower()
                            dsec = _parse_dur_sec_v186(cdur)
                            if not allow_mix_seed and any(b in ctl for b in _MIX_BAD_V186):
                                continue
                            if not allow_long_seed and dsec >= 600:
                                continue
                            if 0 < dsec < 45:
                                continue
                            if any(bad in ctl for bad in ("full movie", "official trailer", "teaser", "news live", "podcast", "interview", "reaction", "status video", "whatsapp status")):
                                continue
                            pk, ts = _song_sig_v186(ctitle)
                            if any(_is_same_song_v186(pk, ts, spk, sts) for spk, sts in seen_sigs):
                                continue
                            art_n = _norm_artist_v186(cartist)
                            if art_n and artist_cnt.get(art_n, 0) >= 3:
                                continue
                            seen_ids.add(cvid)
                            seen_sigs.append((pk, ts))
                            if art_n:
                                artist_cnt[art_n] = artist_cnt.get(art_n, 0) + 1
                            icopy = dict(it)
                            icopy["isMix"] = False
                            items.append(icopy)
                            if len(items) >= 24:
                                break

                    _absorb_radio(rel_raw)

                    if len(items) < 8:
                        try:
                            clean_seed = re.sub(r"\([^)]*\)|\[[^\]]*\]|\|.*$", " ", cur_t or "").strip()
                            clean_seed = re.sub(r"\b(lyrical|official|video|audio|full song|hd|4k|song)\b", " ", clean_seed, flags=re.I)
                            clean_seed = re.sub(r"\s+", " ", clean_seed).strip()[:32]
                            if hint and hint.lower() not in ("youtube music", "zee music company", "t-series", "sony music india", "yrf", "tips official", "saregama music"):
                                fallback_q = f"{hint} {mood_q} songs"
                            elif clean_seed:
                                fallback_q = f"{clean_seed} {mood_q} songs"
                            else:
                                fallback_q = f"{mood_q} songs"
                            s_extra, _ = _do_fast_search(fallback_q)
                            _absorb_radio(s_extra or [])
                        except Exception:
                            pass

                    if items:
                        _YTM_REL_CACHE[rkey] = (items, time.time() + 600)
                        _prewarm_vids([it["id"] for it in items[:3]])
                    return _reply_json(conn, 200, {"ok": True, "items": items})

                elif parsed.path == "/stream":
                    vid = (qs.get("id", [""])[0] or "").strip()
                    if len(vid) != 11:
                        return _reply_json(conn, 400, {"ok": False, "err": "bad_id"})
                    best_u, best_h, err = _resolve_stream_info(vid, force=False)
                    if not best_u:
                        return _reply_json(conn, 404, {"ok": False, "err": err or "no_audio"})
                    _tok_q = f"&tok={_YTM_BRIDGE_TOKEN}" if _YTM_BRIDGE_TOKEN else ""
                    proxy_u = f"http://127.0.0.1:{_YTM_SOCK_PORT}/proxy?id={vid}{_tok_q}"
                    cache_u = f"http://127.0.0.1:{_YTM_SOCK_PORT}/cache?id={vid}{_tok_q}"
                    return _reply_json(conn, 200, {
                        "ok": True,
                        "url": best_u,
                        "proxy_url": proxy_u,
                        "cache_url": cache_u,
                        "headers": best_h,
                    })

                elif parsed.path == "/formats":
                    vid = (qs.get("id", [""])[0] or "").strip()
                    if len(vid) != 11:
                        return _reply_json(conn, 400, {"ok": False, "err": "bad_id"})
                    data, err = _extract_formats_info(vid, force=False)
                    if not data:
                        return _reply_json(conn, 404, {"ok": False, "err": err or "no_formats"})
                    return _reply_json(conn, 200, data)

                elif parsed.path == "/video_stream":
                    vid = (qs.get("id", [""])[0] or "").strip()
                    q_req = (qs.get("q", ["Auto"])[0] or "Auto").strip()
                    lang_req = (qs.get("lang", [""])[0] or "").strip()
                    force_req = (qs.get("force", ["0"])[0] or "0").strip() == "1"
                    prog_only = (qs.get("prog", ["0"])[0] or "0").strip() == "1"
                    if len(vid) != 11:
                        return _reply_json(conn, 400, {"ok": False, "err": "bad_id"})
                    data, err = _extract_formats_info(vid, force=force_req)
                    if not data or not data.get("videos"):
                        return _reply_json(conn, 404, {"ok": False, "err": err or "no_video"})
                    vids = data["videos"]
                    ats = data.get("audio_tracks") or []
                    def_lang = str((data.get("audio") or {}).get("default_lang") or (ats[0].get("lang") if ats else "orig"))
                    chosen_a = None
                    if lang_req and ats:
                        lr = lang_req.lower()
                        for _at in ats:
                            if str(_at.get("lang") or "").lower() == lr or str(_at.get("code") or "").lower() == lr:
                                chosen_a = _at
                                break
                    if chosen_a is None and ats:
                        chosen_a = ats[0]
                    want_alt_lang = bool(lang_req and chosen_a and (not chosen_a.get("is_original")) and str(chosen_a.get("lang") or "") != def_lang)

                    pool = [c for c in vids if c.get("progressive")] if (prog_only and not want_alt_lang) else vids
                    if not pool:
                        pool = vids
                    chosen = None
                    if q_req.lower() == "auto":
                        for cand in pool:
                            if cand.get("height", 0) in (720, 480):
                                chosen = cand
                                break
                        if chosen is None:
                            chosen = pool[-1]
                    else:
                        m_num = _re.search(r"(\d+)", q_req)
                        target_h = int(m_num.group(1)) if m_num else 720
                        for cand in pool:
                            if cand.get("height", 0) <= target_h:
                                chosen = cand
                                break
                        if chosen is None:
                            chosen = pool[-1]

                    v_url = chosen.get("video_url", "")
                    is_prog_out = bool(chosen.get("progressive", False))
                    a_url = chosen.get("audio_url", "")
                    hdrs_out = dict(chosen.get("headers") or {})
                    if chosen_a and chosen_a.get("url"):
                        if want_alt_lang and is_prog_out:
                            if chosen.get("alt_video_url"):
                                v_url = chosen["alt_video_url"]
                                is_prog_out = False
                            else:
                                for cand in vids:
                                    if (not cand.get("progressive")) and cand.get("video_url"):
                                        v_url = cand["video_url"]
                                        hdrs_out = dict(cand.get("headers") or hdrs_out)
                                        is_prog_out = False
                                        break
                        if not is_prog_out:
                            a_url = chosen_a["url"]
                            if chosen_a.get("headers"):
                                for hk, hv in chosen_a["headers"].items():
                                    hdrs_out.setdefault(hk, hv)
                    return _reply_json(conn, 200, {
                        "ok": True,
                        "video_url": v_url,
                        "audio_url": "" if is_prog_out else a_url,
                        "headers": hdrs_out,
                        "label": chosen.get("label", q_req),
                        "progressive": is_prog_out,
                        "audio_lang": chosen_a.get("lang", def_lang) if chosen_a else def_lang,
                        "audio_label": chosen_a.get("label", "Original") if chosen_a else "Original",
                    })

                elif parsed.path == "/dl_start":
                    vid = (qs.get("id", [""])[0] or "").strip()
                    mode = (qs.get("mode", ["audio"])[0] or "audio").strip().lower()
                    fmt = (qs.get("fmt", ["m4a"])[0] or "m4a").strip().lower()
                    q = (qs.get("q", ["320"])[0] or "320").strip()
                    folder = (qs.get("folder", ["music"])[0] or "music").strip().lower()
                    name = (qs.get("name", [vid])[0] or vid).strip()
                    if len(vid) != 11:
                        return _reply_json(conn, 400, {"ok": False, "err": "bad_id"})
                    jid = uuid.uuid4().hex[:10]
                    _done_j = [k for k, v in _YTM_DL_JOBS.items() if v.get("done")]
                    if len(_done_j) > 40:
                        for k in _done_j[:-40]: _YTM_DL_JOBS.pop(k, None)
                    _YTM_DL_JOBS[jid] = {"pct": 0, "stage": "Starting...", "speed": "", "paused": False, "cancelled": False, "done": False, "err": "", "file": ""}
                    threading.Thread(target=_run_dl_job, args=(jid, vid, mode, fmt, q, folder, name), daemon=True).start()
                    return _reply_json(conn, 200, {"ok": True, "job": jid})

                elif parsed.path == "/dl_status":
                    jid = (qs.get("job", [""])[0] or "").strip()
                    st = _YTM_DL_JOBS.get(jid)
                    if not st:
                        return _reply_json(conn, 404, {"ok": False, "err": "unknown_job"})
                    return _reply_json(conn, 200, st)

                elif parsed.path == "/dl_pause":
                    jid = (qs.get("job", [""])[0] or "").strip()
                    st_j = _YTM_DL_JOBS.get(jid)
                    if not st_j:
                        return _reply_json(conn, 404, {"ok": False, "err": "unknown_job"})
                    st_j["paused"] = not bool(st_j.get("paused", False))
                    return _reply_json(conn, 200, {"ok": True, "paused": bool(st_j["paused"])})

                elif parsed.path == "/dl_cancel":
                    jid = (qs.get("job", [""])[0] or "").strip()
                    st_j = _YTM_DL_JOBS.get(jid)
                    if not st_j:
                        return _reply_json(conn, 404, {"ok": False, "err": "unknown_job"})
                    st_j["cancelled"] = True
                    st_j["paused"] = False
                    st_j["err"] = "Cancelled"
                    st_j["done"] = True
                    return _reply_json(conn, 200, {"ok": True, "cancelled": True})

                elif parsed.path == "/cache":
                    vid = (qs.get("id", [""])[0] or "").strip()
                    if len(vid) != 11:
                        return _reply_json(conn, 400, {"ok": False, "err": "bad_id"})
                    fp, cerr = _download_cache_audio(vid)
                    if not fp:
                        return _reply_json(conn, 500, {"ok": False, "err": cerr or "cache_fail"})
                    return _reply_json(conn, 200, {"ok": True, "file": fp})

                elif parsed.path == "/captions_list":
                    vid = (qs.get("id", [""])[0] or "").strip()
                    if len(vid) != 11:
                        return _reply_json(conn, 400, {"ok": False, "err": "bad_id"})
                    data, _ = _extract_formats_info(vid, force=False)
                    caps = list((data or {}).get("captions") or [])
                    if not caps:
                        caps = _fetch_innertube_captions_list(vid)
                        if data is not None and caps:
                            data["captions"] = caps
                    return _reply_json(conn, 200, {"ok": True, "captions": caps})

                elif parsed.path == "/captions":
                    vid = (qs.get("id", [""])[0] or "").strip()
                    lang_req = (qs.get("lang", [""])[0] or "").strip()
                    if len(vid) != 11:
                        return _reply_json(conn, 400, {"ok": False, "err": "bad_id"})
                    data, _ = _extract_formats_info(vid, force=False)
                    caps = list((data or {}).get("captions") or [])
                    cues, clbl = _fetch_captions_cues(vid, lang_req, caps)
                    return _reply_json(conn, 200, {"ok": True, "lang": lang_req, "label": clbl, "cues": cues})

                elif parsed.path == "/proxy":
                    vid = (qs.get("id", [""])[0] or "").strip()
                    lang_req = (qs.get("lang", [""])[0] or "").strip()
                    if len(vid) != 11:
                        return _reply_empty(conn, 400)
                    best_u, best_h = "", {}
                    if lang_req:
                        _pdata, _ = _extract_formats_info(vid, force=False)
                        for _at in ((_pdata or {}).get("audio_tracks") or []):
                            if str(_at.get("lang") or "").lower() == lang_req.lower() or str(_at.get("code") or "").lower() == lang_req.lower():
                                best_u = _at.get("url") or ""
                                best_h = _at.get("headers") or {}
                                break
                    if not best_u:
                        best_u, best_h, _ = _resolve_stream_info(vid, force=False)
                    if not best_u:
                        return _reply_empty(conn, 404)

                    def _open_up(u_url, u_hdrs):
                        h_req = dict(u_hdrs or {})
                        h_req.setdefault("User-Agent", _WEB_UA)
                        h_req["Accept"] = "*/*"
                        if "range" in in_hdrs:
                            h_req["Range"] = in_hdrs["range"]
                        elif method == "HEAD":
                            h_req["Range"] = "bytes=0-0"
                        req_obj = urllib.request.Request(u_url, headers=h_req)
                        return urllib.request.urlopen(req_obj, timeout=15, context=_SSL_CTX)

                    resp = None
                    try:
                        resp = _open_up(best_u, best_h)
                    except Exception:
                        best_u, best_h = "", {}
                        if lang_req:
                            _pdata2, _ = _extract_formats_info(vid, force=True)
                            for _at2 in ((_pdata2 or {}).get("audio_tracks") or []):
                                if str(_at2.get("lang") or "").lower() == lang_req.lower() or str(_at2.get("code") or "").lower() == lang_req.lower():
                                    best_u = _at2.get("url") or ""
                                    best_h = _at2.get("headers") or {}
                                    break
                        if not best_u:
                            best_u, best_h, _ = _resolve_stream_info(vid, force=True)
                        if not best_u:
                            return _reply_empty(conn, 502)
                        try:
                            resp = _open_up(best_u, best_h)
                        except Exception:
                            return _reply_empty(conn, 502)

                    try:
                        st_code = getattr(resp, "status", 200)
                        if method == "HEAD":
                            st_code = 200
                        reason = _STATUS_TXT.get(st_code, "OK")
                        ctype = resp.headers.get("Content-Type", "audio/mp4")
                        clen = resp.headers.get("Content-Length")
                        crange = resp.headers.get("Content-Range")
                        if method == "HEAD" and crange and "/" in crange:
                            tot = crange.rsplit("/", 1)[-1].strip()
                            if tot.isdigit():
                                clen = tot
                                crange = None

                        resp_lines = [
                            f"HTTP/1.1 {st_code} {reason}",
                            f"Content-Type: {ctype}",
                            "Accept-Ranges: bytes",
                            "Connection: close",
                        ]
                        if clen:
                            resp_lines.append(f"Content-Length: {clen}")
                        if crange:
                            resp_lines.append(f"Content-Range: {crange}")
                        conn.sendall(("\r\n".join(resp_lines) + "\r\n\r\n").encode("ascii"))

                        if method != "HEAD":
                            while True:
                                chunk = resp.read(65536)
                                if not chunk:
                                    break
                                conn.sendall(chunk)
                    finally:
                        try:
                            resp.close()
                        except Exception:
                            pass
                    return

                return _reply_empty(conn, 404)
            except (BrokenPipeError, ConnectionResetError, TimeoutError, socket.timeout):
                pass
            except Exception as ex:
                _reply_json(conn, 500, {"ok": False, "err": str(ex)[:140]})
            finally:
                try:
                    conn.close()
                except Exception:
                    pass

        srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        srv.bind(("127.0.0.1", 0))
        srv.listen(32)
        _YTM_SOCK_PORT = srv.getsockname()[1]
        try:
            from jnius import autoclass as _ytm_ac
            _pap_c = _ytm_ac('com.clipflowapps.clipflowsaver.ProAudioPlayer')
            if not _YTM_BRIDGE_TOKEN:
                _tok_c2 = secrets.token_hex(16)
                _pap_c.setYtmBridgeToken(_tok_c2)
                _YTM_BRIDGE_TOKEN = _tok_c2
            else:
                _pap_c.setYtmBridgeToken(_YTM_BRIDGE_TOKEN)
            _pap_c.setYtmBridgePort(None, int(_YTM_SOCK_PORT))
        except Exception:
            pass

        def _accept_loop():
            while True:
                try:
                    c, _ = srv.accept()
                    threading.Thread(target=_handle_conn, args=(c,), daemon=True).start()
                except Exception:
                    break

        threading.Thread(target=_accept_loop, daemon=True).start()
        if _YTM_AUTH_COOKIE:
            threading.Thread(target=lambda: _innertube_browse_ex("home", force=False), daemon=True).start()
        else:
            threading.Thread(target=lambda: _do_fast_search("Bollywood love mashup nonstop mix 2026"), daemon=True).start()
        return _YTM_SOCK_PORT
    except Exception as _se:
        print("YTM socket bridge err:", _se)
        return 0



# --- MYTUBE_IOS_PHONE_THEME_V274_START ---
def _open_phone_themes_app_v274():
    if not ANDROID_READY:
        try:
            show_toast("Phone Themes app Android par khulega")
        except Exception:
            pass
        return False
    try:
        from jnius import autoclass
        PythonActivity = autoclass("org.kivy.android.PythonActivity")
        Intent = autoclass("android.content.Intent")
        Settings = autoclass("android.provider.Settings")
        act = PythonActivity.mActivity
        if act is None:
            return False
        pm = act.getPackageManager()
        oem_theme_pkgs = [
            "com.android.thememanager",
            "com.samsung.android.themestore",
            "com.heytap.themestore",
            "com.nearme.themespace",
            "com.oppo.thememanager",
            "com.oneplus.skin",
            "com.bbk.theme",
            "com.huawei.android.thememanager",
            "com.hihonor.android.thememanager",
            "com.transsion.theme",
            "com.nothing.customization",
            "com.google.android.apps.wallpaper",
        ]
        for pkg in oem_theme_pkgs:
            try:
                it = pm.getLaunchIntentForPackage(pkg)
                if it is not None:
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    act.startActivity(it)
                    try:
                        show_toast("Phone Themes khul gaya — theme set karke wapas aayein!")
                    except Exception:
                        pass
                    return True
            except Exception:
                continue
        try:
            it_wp = Intent(Intent.ACTION_SET_WALLPAPER)
            it_wp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            act.startActivity(Intent.createChooser(it_wp, "Phone Theme / Wallpaper Chunein"))
            return True
        except Exception:
            pass
        try:
            it_st = Intent(Settings.ACTION_DISPLAY_SETTINGS)
            it_st.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            act.startActivity(it_st)
            return True
        except Exception:
            pass
    except Exception as _ex:
        try:
            show_toast(f"Themes open error: {_ex}")
        except Exception:
            pass
    return False


def _read_phone_dynamic_theme_v274(is_light):
    def _argb_to_rgba(col_int):
        r = ((col_int >> 16) & 0xFF) / 255.0
        g = ((col_int >> 8) & 0xFF) / 255.0
        b = (col_int & 0xFF) / 255.0
        return (r, g, b, 1.0)

    def _ensure_vibrant(rgba, light_ui):
        r, g, b, _ = rgba
        lum = 0.299 * r + 0.587 * g + 0.114 * b
        mx, mn = max(r, g, b), min(r, g, b)
        sat = (mx - mn) / max(mx, 0.001)
        if sat < 0.12:
            return (0.0, 0.478, 1.0, 1.0) if light_ui else (0.039, 0.518, 1.0, 1.0)
        if light_ui and lum > 0.68:
            f = 0.58 / max(lum, 0.01)
            return (min(1.0, r * f), min(1.0, g * f), min(1.0, b * f), 1.0)
        if (not light_ui) and lum < 0.34:
            return (min(1.0, r + 0.26), min(1.0, g + 0.26), min(1.0, b + 0.26), 1.0)
        return (r, g, b, 1.0)

    if ANDROID_READY:
        try:
            from jnius import autoclass
            PythonActivity = autoclass("org.kivy.android.PythonActivity")
            BuildVersion = autoclass("android.os.Build$VERSION")
            act = PythonActivity.mActivity
            if act is not None:
                res = act.getResources()
                if BuildVersion.SDK_INT >= 31:
                    c_names = (
                        ["system_accent1_600", "system_accent1_500", "system_accent1_400"]
                        if is_light
                        else ["system_accent1_300", "system_accent1_200", "system_accent1_400"]
                    )
                    for cname in c_names:
                        try:
                            cid = res.getIdentifier(cname, "color", "android")
                            if cid != 0:
                                ci = res.getColor(cid, act.getTheme())
                                acc = _ensure_vibrant(_argb_to_rgba(ci), is_light)
                                hex_s = "#%02X%02X%02X" % (int(acc[0] * 255), int(acc[1] * 255), int(acc[2] * 255))
                                return {"ok": True, "source": "Phone Theme", "rgba": acc, "hex": hex_s}
                        except Exception:
                            continue
                if BuildVersion.SDK_INT >= 27:
                    try:
                        WM = autoclass("android.app.WallpaperManager")
                        wm = WM.getInstance(act)
                        wc = wm.getWallpaperColors(1)
                        if wc is not None:
                            pc = wc.getPrimaryColor()
                            if pc is not None:
                                ci = pc.toArgb()
                                acc = _ensure_vibrant(_argb_to_rgba(ci), is_light)
                                hex_s = "#%02X%02X%02X" % (int(acc[0] * 255), int(acc[1] * 255), int(acc[2] * 255))
                                return {"ok": True, "source": "Wallpaper", "rgba": acc, "hex": hex_s}
                    except Exception:
                        pass
        except Exception:
            pass
    fb = (0.0, 0.478, 1.0, 1.0) if is_light else (0.039, 0.518, 1.0, 1.0)
    return {"ok": False, "source": "System", "rgba": fb, "hex": "#007AFF"}


from kivy.uix.behaviors import ButtonBehavior as _IosBtnBehav
from kivy.uix.widget import Widget as _IosWidgetBase


class IosStyleBar(_IosWidgetBase):
    def __init__(self, initial_style="ios", on_style=None, on_open_themes=None, **kwargs):
        super().__init__(**kwargs)
        self._style = initial_style if initial_style in ("ios", "classic") else "ios"
        self._on_style = on_style
        self._on_open_themes = on_open_themes
        self._is_light = True
        self._acc_rgba = (0.0, 0.478, 1.0, 1.0)
        self._items = [
            ("ios", "iOS UI"),
            ("classic", "Classic"),
        ]
        self._lbls = []
        for _k, _t in self._items:
            lb = Label(text=_t, size_hint=(None, None), font_size="11.5sp", bold=True, halign="center", valign="middle")
            lb.bind(size=lambda w, s: setattr(w, "text_size", s))
            self._lbls.append(lb)
            self.add_widget(lb)
        self._redraw_trig = Clock.create_trigger(self._redraw, -1)
        self.bind(pos=self._redraw_trig, size=self._redraw_trig)

    def set_state(self, style_key, is_light_ui=True, acc_rgba=None):
        if style_key in ("ios", "classic"):
            self._style = style_key
        self._is_light = bool(is_light_ui)
        if acc_rgba is not None:
            self._acc_rgba = acc_rgba
        self._redraw_trig()

    def _redraw(self, *_):
        from kivy.graphics import Color, RoundedRectangle, Line
        from kivy.metrics import dp
        x, y = self.pos
        w, h = self.size
        if w <= 2 or h <= 2:
            return
        n = len(self._items)
        pad = dp(3)
        seg_w = (w - pad * 2) / float(n)
        is_l = self._is_light
        r, g, b, _ = self._acc_rgba

        self.canvas.before.clear()
        with self.canvas.before:
            Color(*((0.890, 0.890, 0.914, 1) if is_l else (0.110, 0.110, 0.118, 1)))
            RoundedRectangle(pos=(x, y), size=(w, h), radius=[dp(13)])
            if not is_l:
                Color(1, 1, 1, 0.08)
                Line(rounded_rectangle=(x + 0.5, y + 0.5, w - 1, h - 1, dp(13)), width=1.0)

            for idx, (key, _) in enumerate(self._items):
                sx = x + pad + idx * seg_w
                sy = y + pad
                sw = seg_w - dp(1.5)
                sh = h - pad * 2
                if key == self._style:
                    if is_l:
                        Color(0, 0, 0, 0.07)
                        RoundedRectangle(pos=(sx, sy - dp(1)), size=(sw, sh), radius=[dp(10)])
                        Color(1, 1, 1, 1)
                    else:
                        Color(0.227, 0.227, 0.243, 1)
                    RoundedRectangle(pos=(sx, sy), size=(sw, sh), radius=[dp(10)])
                elif key == "open_themes":
                    Color(r, g, b, 0.14 if is_l else 0.24)
                    RoundedRectangle(pos=(sx + dp(1), sy), size=(sw - dp(1), sh), radius=[dp(10)])

        for idx, ((key, _), lb) in enumerate(zip(self._items, self._lbls)):
            sx = x + pad + idx * seg_w
            lb.pos = (sx, y)
            lb.size = (seg_w, h)
            if key == self._style:
                lb.color = (0.04, 0.04, 0.06, 1) if is_l else (1, 1, 1, 1)
            elif key == "open_themes":
                lb.color = (r * 0.82, g * 0.82, b * 0.82, 1) if is_l else (min(1.0, r + 0.24), min(1.0, g + 0.24), min(1.0, b + 0.24), 1)
            else:
                lb.color = (0.38, 0.38, 0.42, 1) if is_l else (0.64, 0.64, 0.68, 1)

    def on_touch_down(self, touch):
        if self.collide_point(*touch.pos):
            n = len(self._items)
            idx = int((touch.x - self.x) / max(1.0, self.width / float(n)))
            idx = max(0, min(n - 1, idx))
            key = self._items[idx][0]
            if key == "open_themes":
                if self._on_open_themes:
                    self._on_open_themes()
            else:
                self._style = key
                self._redraw_trig()
                if self._on_style:
                    self._on_style(key)
            return True
        return super().on_touch_down(touch)


class IosTileCard(_IosBtnBehav, _IosWidgetBase):
    def __init__(self, title, subtitle, icon_kind, rgb, **kwargs):
        super().__init__(**kwargs)
        self._title_txt = title
        self._sub_txt = subtitle
        self._icon_kind = icon_kind
        self._rgb = rgb
        self._is_light = True
        self._ui_style = "ios"
        self._pressed = False
        self._phone_tint = None
        self._accent_rgba = (0.0, 0.478, 1.0, 1.0)
        self._icon_img = None
        try:
            from kivy.uix.image import Image as _IosIcImg
            _ic_p = os.path.join(os.path.dirname(os.path.abspath(__file__)), "assets", "icons", f"ic_{icon_kind}.png")
            if os.path.isfile(_ic_p):
                self._icon_img = _IosIcImg(source=_ic_p, fit_mode="contain", size_hint=(None, None))
                self.add_widget(self._icon_img)
        except Exception:
            self._icon_img = None

        self._title_lbl = Label(
            text=title, size_hint=(None, None), font_size="14.2sp", bold=True,
            halign="left", valign="middle", shorten=True, shorten_from="right"
        )
        self._title_lbl.bind(size=lambda w, s: setattr(w, "text_size", s))
        self._sub_lbl = Label(
            text=subtitle, size_hint=(None, None), font_size="11.2sp",
            halign="left", valign="middle", shorten=True, shorten_from="right"
        )
        self._sub_lbl.bind(size=lambda w, s: setattr(w, "text_size", s))
        self._chev_lbl = Label(
            text="", size_hint=(None, None), font_size="13.5sp", bold=True, halign="right", valign="middle"
        )
        self._chev_lbl.bind(size=lambda w, s: setattr(w, "text_size", s))
        self.add_widget(self._title_lbl)
        self.add_widget(self._sub_lbl)
        self.add_widget(self._chev_lbl)
        self._redraw_trig = Clock.create_trigger(self._redraw, -1)
        self.bind(pos=self._redraw_trig, size=self._redraw_trig)

    def apply_theme(self, *args, **kwargs):
        pass

    def apply_ios_theme(self, is_light=True, ui_style="ios", phone_tint=None, accent_rgba=None):
        self._is_light = bool(is_light)
        self._ui_style = ui_style if ui_style in ("ios", "classic") else "ios"
        self._phone_tint = phone_tint
        if accent_rgba is not None:
            self._accent_rgba = accent_rgba
        self._redraw_trig()

    def on_press(self):
        self._pressed = True
        self._redraw_trig()

    def on_release(self):
        self._pressed = False
        self._redraw_trig()

    def _draw_vector_icon(self, cx, cy, s, col):
        from kivy.graphics import Color, Line, Ellipse, RoundedRectangle, Triangle
        from kivy.metrics import dp
        k = self._icon_kind
        Color(*col)
        lw = dp(1.9)
        if k == "music":
            Ellipse(pos=(cx - s * 0.42, cy - s * 0.46), size=(s * 0.36, s * 0.28))
            Ellipse(pos=(cx + s * 0.08, cy - s * 0.36), size=(s * 0.36, s * 0.28))
            Line(points=[cx - s * 0.09, cy - s * 0.32, cx - s * 0.09, cy + s * 0.36, cx + s * 0.41, cy + s * 0.46, cx + s * 0.41, cy - s * 0.22], width=lw)
        elif k == "youtube":
            Triangle(points=[cx - s * 0.22, cy - s * 0.32, cx - s * 0.22, cy + s * 0.32, cx + s * 0.36, cy])
        elif k == "browser":
            r = s * 0.44
            Line(circle=(cx, cy, r), width=lw * 0.9)
            Line(ellipse=(cx - r * 0.48, cy - r, r * 0.96, r * 2.0), width=lw * 0.78)
            Line(points=[cx - r, cy, cx + r, cy], width=lw * 0.78)
        elif k == "downloads":
            RoundedRectangle(pos=(cx - s * 0.44, cy - s * 0.34), size=(s * 0.88, s * 0.56), radius=[dp(3)])
            RoundedRectangle(pos=(cx - s * 0.44, cy + s * 0.14), size=(s * 0.42, s * 0.22), radius=[dp(2.5)])
        elif k == "library":
            RoundedRectangle(pos=(cx - s * 0.44, cy - s * 0.34), size=(s * 0.88, s * 0.64), radius=[dp(4)])
            if self._ui_style != "classic":
                Color(self._rgb[0], self._rgb[1], self._rgb[2], 1.0)
            else:
                Color(1, 1, 1, 1)
            Triangle(points=[cx - s * 0.12, cy - s * 0.16, cx - s * 0.12, cy + s * 0.16, cx + s * 0.20, cy])
        elif k == "studio":
            bars = [(-0.34, 0.36), (-0.11, 0.74), (0.12, 0.52), (0.35, 0.84)]
            bw = s * 0.15
            for bx, bh in bars:
                RoundedRectangle(pos=(cx + s * bx - bw * 0.5, cy - s * bh * 0.5), size=(bw, s * bh), radius=[dp(2)])
        elif k == "whatsapp":
            r = s * 0.42
            Line(circle=(cx, cy, r), width=lw * 0.95)
            Line(points=[cx, cy + s * 0.22, cx, cy - s * 0.20], width=lw * 0.95)
            Line(points=[cx - s * 0.18, cy - s * 0.04, cx, cy - s * 0.22, cx + s * 0.18, cy - s * 0.04], width=lw * 0.95)
        elif k == "locker":
            Line(circle=(cx, cy + s * 0.16, s * 0.22, -90, 90), width=lw * 1.05)
            RoundedRectangle(pos=(cx - s * 0.36, cy - s * 0.40), size=(s * 0.72, s * 0.56), radius=[dp(4)])
        elif k == "security":
            Line(points=[cx, cy + s * 0.44, cx + s * 0.36, cy + s * 0.24, cx + s * 0.30, cy - s * 0.18, cx, cy - s * 0.44, cx - s * 0.30, cy - s * 0.18, cx - s * 0.36, cy + s * 0.24, cx, cy + s * 0.44], width=lw * 0.95)
            Line(points=[cx - s * 0.15, cy - s * 0.02, cx - s * 0.03, cy - s * 0.14, cx + s * 0.18, cy + s * 0.12], width=lw * 0.95)
        else:
            Line(points=[cx, cy + s * 0.36, cx, cy - s * 0.12], width=lw)
            Line(points=[cx - s * 0.22, cy + s * 0.06, cx, cy - s * 0.16, cx + s * 0.22, cy + s * 0.06], width=lw)
            Line(points=[cx - s * 0.34, cy - s * 0.34, cx + s * 0.34, cy - s * 0.34], width=lw)

    def _redraw(self, *_):
        if getattr(self, "_chev_lbl", None) is not None:
            self._chev_lbl.text = ""
            self._chev_lbl.opacity = 0.0
        if getattr(self, "_ui_style", "ios") == "classic":
            return self._redraw_classic_soft_heavy_v278()
        _keep = (getattr(self, "_title_lbl", None), getattr(self, "_sub_lbl", None), getattr(self, "_chev_lbl", None))
        for _ch in list(self.children):
            if _ch not in _keep:
                _ch.opacity = 1.0
        res = self._redraw_ios_v277_orig(*_)
        if getattr(self, "_chev_lbl", None) is not None:
            self._chev_lbl.text = ""
            self._chev_lbl.opacity = 0.0
        return res

    def _redraw_classic_soft_heavy_v278(self):
        from kivy.graphics import Color, RoundedRectangle, Rectangle, Line
        from kivy.metrics import dp
        x, y = self.pos
        w, h = self.size
        if w <= 2 or h <= 2:
            return
        is_l = bool(getattr(self, "_is_light", True))
        r, g, b = getattr(self, "_rgb", (0.0, 0.478, 1.0))
        rad = dp(20)

        _keep = (getattr(self, "_title_lbl", None), getattr(self, "_sub_lbl", None), getattr(self, "_chev_lbl", None))
        for _ch in list(self.children):
            if _ch not in _keep:
                _ch.opacity = 0.0
        if getattr(self, "_chev_lbl", None) is not None:
            self._chev_lbl.text = ""
            self._chev_lbl.opacity = 0.0

        card_bg = (1.0, 1.0, 1.0, 1.0) if is_l else (0.122, 0.122, 0.130, 1.0)
        card_bd = (0.0, 0.0, 0.0, 0.055) if is_l else (1.0, 1.0, 1.0, 0.095)

        kind = getattr(self, "_icon_kind", "queue")
        mode_tag = "light" if is_l else "dark"
        base_dir = os.path.dirname(os.path.abspath(__file__))
        png_cand1 = os.path.join(base_dir, "assets", "classic_icons", f"{kind}_{mode_tag}.png")
        png_cand2 = os.path.join("assets", "classic_icons", f"{kind}_{mode_tag}.png")
        png_src = png_cand1 if os.path.isfile(png_cand1) else (png_cand2 if os.path.isfile(png_cand2) else "")

        self.canvas.before.clear()
        with self.canvas.before:
            if is_l:
                Color(0.0, 0.0, 0.0, 0.032)
                RoundedRectangle(pos=(x, y - dp(3.0)), size=(w, h), radius=[rad])
                Color(0.0, 0.0, 0.0, 0.022)
                RoundedRectangle(pos=(x, y - dp(1.2)), size=(w, h), radius=[rad])
            Color(*card_bg)
            RoundedRectangle(pos=(x, y), size=(w, h), radius=[rad])
            Color(*card_bd)
            Line(rounded_rectangle=(x + 0.5, y + 0.5, w - 1, h - 1, rad), width=dp(0.9))

            pad_x = dp(11)
            pad_top = dp(8)
            if png_src:
                isz = dp(48)
                ix = x + pad_x
                iy = y + h - pad_top - isz
                Color(1.0, 1.0, 1.0, 1.0)
                Rectangle(source=png_src, pos=(ix, iy), size=(isz, isz))
            else:
                isz = dp(44)
                ix = x + dp(13)
                iy = y + h - dp(10) - isz
                irad = dp(15)
                Color(r, g, b, 0.14 if is_l else 0.22)
                RoundedRectangle(pos=(ix + dp(1), iy - dp(2.8)), size=(isz - dp(2), isz), radius=[irad])
                Color(r, g, b, 0.18 if is_l else 0.28)
                RoundedRectangle(pos=(ix, iy), size=(isz, isz), radius=[irad])
                Color(1.0, 1.0, 1.0, 0.35 if is_l else 0.10)
                RoundedRectangle(pos=(ix + dp(2), iy + isz * 0.48), size=(isz - dp(4), isz * 0.46), radius=[irad, irad, dp(6), dp(6)])
                Color(r, g, b, 0.22 if is_l else 0.35)
                Line(rounded_rectangle=(ix + 0.8, iy + 0.8, isz - 1.6, isz - 1.6, irad), width=dp(1.2))
                if hasattr(self, "_draw_vector_icon"):
                    self._draw_vector_icon(ix + isz * 0.5, iy + isz * 0.5, isz * 0.58, (r, g, b, 1.0))

            if getattr(self, "_pressed", False):
                Color(0, 0, 0, 0.05) if is_l else Color(1, 1, 1, 0.07)
                RoundedRectangle(pos=(x, y), size=(w, h), radius=[rad])

        self._title_lbl.pos = (x + dp(13), y + dp(27))
        self._title_lbl.size = (w - dp(26), dp(22))
        self._title_lbl.color = (0.05, 0.05, 0.08, 1.0) if is_l else (0.98, 0.98, 1.0, 1.0)

        self._sub_lbl.pos = (x + dp(13), y + dp(10))
        self._sub_lbl.size = (w - dp(26), dp(17))
        self._sub_lbl.color = (0.46, 0.46, 0.52, 1.0) if is_l else (0.58, 0.58, 0.63, 1.0)

    def _redraw_ios_v277_orig(self, *_):
        from kivy.graphics import Color, RoundedRectangle, Line
        from kivy.metrics import dp
        x, y = self.pos
        w, h = self.size
        if w <= 2 or h <= 2:
            return
        is_l = self._is_light
        st = self._ui_style
        r, g, b = self._rgb
        rad = dp(22) if st != "classic" else dp(16)

        if st == "phone" and self._phone_tint is not None:
            pr, pg, pb, _ = self._phone_tint
            if is_l:
                card_bg = (min(1.0, 0.962 + pr * 0.038), min(1.0, 0.962 + pg * 0.038), min(1.0, 0.962 + pb * 0.038), 1.0)
                card_bd = (pr, pg, pb, 0.20)
            else:
                card_bg = (0.090 + pr * 0.060, 0.090 + pg * 0.060, 0.100 + pb * 0.060, 1.0)
                card_bd = (pr, pg, pb, 0.28)
        elif st == "ios":
            ar, ag, ab, _ = self._accent_rgba
            card_bg = (1.0, 1.0, 1.0, 1.0) if is_l else (0.082, 0.090, 0.110, 1.0)
            card_bd = (ar, ag, ab, 0.22 if is_l else 0.30)
        else:
            card_bg = (1.0, 1.0, 1.0, 1.0) if is_l else (0.125, 0.125, 0.130, 1.0)
            card_bd = (0.85, 0.87, 0.91, 1.0) if is_l else (0.22, 0.22, 0.24, 1.0)

        self.canvas.before.clear()
        with self.canvas.before:
            if is_l and st != "classic":
                Color(0.0, 0.0, 0.0, 0.038)
                RoundedRectangle(pos=(x, y - dp(2.5)), size=(w, h), radius=[rad])
                Color(0.0, 0.0, 0.0, 0.025)
                RoundedRectangle(pos=(x, y - dp(1.0)), size=(w, h), radius=[rad])
            Color(*card_bg)
            RoundedRectangle(pos=(x, y), size=(w, h), radius=[rad])
            Color(*card_bd)
            Line(rounded_rectangle=(x + 0.5, y + 0.5, w - 1, h - 1, rad), width=dp(0.9))

            pad_x = dp(13)
            pad_top = dp(12)
            isz = dp(38) if st != "classic" else dp(34)
            ix = x + pad_x
            iy = y + h - pad_top - isz
            irad = dp(11) if st != "classic" else dp(10)

            if self._icon_img is not None:
                isz_png = dp(42) if st != "classic" else dp(38)
                iy_png = y + h - dp(10) - isz_png
                Color(r, g, b, 0.22 if is_l else 0.28)
                RoundedRectangle(pos=(ix + dp(2), iy_png - dp(2.2)), size=(isz_png - dp(4), isz_png - dp(2)), radius=[dp(12)])
                self._icon_img.pos = (ix, iy_png)
                self._icon_img.size = (isz_png, isz_png)
                self._icon_img.opacity = 1.0
            elif st != "classic":
                Color(r, g, b, 0.20 if is_l else 0.26)
                RoundedRectangle(pos=(ix + dp(1), iy - dp(2)), size=(isz - dp(2), isz), radius=[irad])
                Color(r, g, b, 1.0)
                RoundedRectangle(pos=(ix, iy), size=(isz, isz), radius=[irad])
                Color(1.0, 1.0, 1.0, 0.20)
                RoundedRectangle(pos=(ix + dp(1.5), iy + isz * 0.52), size=(isz - dp(3), isz * 0.45), radius=[irad, irad, dp(4), dp(4)])
                self._draw_vector_icon(ix + isz * 0.5, iy + isz * 0.5, isz * 0.56, (1.0, 1.0, 1.0, 1.0))
            else:
                Color(r, g, b, 0.14 if is_l else 0.22)
                RoundedRectangle(pos=(ix, iy), size=(isz, isz), radius=[irad])
                self._draw_vector_icon(ix + isz * 0.5, iy + isz * 0.5, isz * 0.54, (r, g, b, 1.0))

            if self._pressed:
                Color(0, 0, 0, 0.06) if is_l else Color(1, 1, 1, 0.08)
                RoundedRectangle(pos=(x, y), size=(w, h), radius=[rad])

        self._title_lbl.pos = (x + dp(13), y + dp(27))
        self._title_lbl.size = (w - dp(26), dp(22))
        self._title_lbl.color = (0.04, 0.04, 0.06, 1.0) if is_l else (0.98, 0.98, 1.0, 1.0)

        self._sub_lbl.pos = (x + dp(13), y + dp(10))
        self._sub_lbl.size = (w - dp(26), dp(17))
        self._sub_lbl.color = (0.48, 0.48, 0.52, 1.0) if is_l else (0.58, 0.58, 0.63, 1.0)

        self._chev_lbl.pos = (x + w - dp(28), y + h - dp(36))
        self._chev_lbl.size = (dp(16), dp(22))
        self._chev_lbl.opacity = 0.0
        ar, ag, ab, _ = self._accent_rgba
        self._chev_lbl.color = (ar, ag, ab, 0.78 if is_l else 0.88)
# --- MYTUBE_IOS_PHONE_THEME_V274_END ---

class MyTubeApp(App):
    def __init__(self, **kwargs):
        super().__init__(**kwargs)
        self._jobs_lock = threading.Lock(); self._job_seq = 0; self.active_jobs = {}
        self.dl_semaphore = threading.Semaphore(4)
        self.last_url = ""; self.last_title = ""; self.last_thumb = ""; self.last_items = []
        self.last_client = None; self.last_meta = ""; self.last_headers = None
        self.last_saved_uri = None; self.last_saved_mime = None
        self._overlay_view = None; self._overlay_lp = None; self._overlay_listeners = []
        self._share_listener = None; self._browser_listener = None
        self._browser_fetch_cache = None; self._cached_data_dir = None

    def active_download_count(self):
        with self._jobs_lock: return len(self.active_jobs)

    def get_safe_data_dir(self):
        if self._cached_data_dir: return self._cached_data_dir
        try:
            d = self.user_data_dir; os.makedirs(d, exist_ok=True); self._cached_data_dir = d; return d
        except Exception:
            ctx = get_app_context()
            if ctx:
                d = str(ctx.getFilesDir().getAbsolutePath()); os.makedirs(d, exist_ok=True); self._cached_data_dir = d; return d
            return "/tmp"

    def state_file_path(self): return os.path.join(self.get_safe_data_dir(), "mytube_state.json")
    def work_dir(self):
        d = os.path.join(self.get_safe_data_dir(), "work"); os.makedirs(d, exist_ok=True); return d

    def save_app_state(self):
        try:
            p = self.state_file_path()
            if p and os.path.exists(p): os.remove(p)
        except Exception: pass

    def load_app_state(self):
        try:
            p = self.state_file_path()
            if p and os.path.exists(p): os.remove(p)
        except Exception: pass
        self.clear_session_ui()

    def clear_session_ui(self):
        try:
            try:
                if getattr(self, "last_url", "") and getattr(self, "last_thumb", ""):
                    getattr(self, "_url_thumbs", {}).__setitem__(self.last_url, self.last_thumb)
            except Exception: pass
            self.last_url = ''
            self.last_title = ''
            self.last_thumb = ''
            self.last_items = []
            self.last_client = None
            self.last_meta = {}
            self.last_headers = {}
        except Exception: pass
        try:
            if getattr(self, 'url_input', None) is not None:
                self.url_input.text = ''
        except Exception: pass
        try:
            if getattr(self, 'reopen_btn', None) is not None:
                self.reopen_btn.height = 0
                self.reopen_btn.opacity = 0
                self.reopen_btn.disabled = True
        except Exception: pass
        try:
            if getattr(self, 'status_lbl', None) is not None and not getattr(self, 'active_jobs', None):
                self.status_lbl.text = 'Ready! Link paste karo, Share karo, ya Google Browser kholo.'
        except Exception: pass
        try:
            from kivy.core.window import Window as _Win
            from kivy.uix.modalview import ModalView as _MV
            for _w in list(_Win.children):
                if isinstance(_w, _MV):
                    try: _w.dismiss()
                    except Exception: pass
        except Exception: pass
        try:
            p = self.state_file_path()
            if p and os.path.exists(p): os.remove(p)
        except Exception: pass

    def build(self):
        # COLD_SHARE_SILENT_V180
        try:
            if ANDROID_READY and PythonActivity.mActivity is not None:
                _ci180 = PythonActivity.mActivity.getIntent()
                if _ci180 is not None and (_ci180.getBooleanExtra('mytube_silent_cold', False) or _ci180.hasExtra('mytube_share_nonce')):
                    if can_draw_overlays():
                        PythonActivity.mActivity.moveTaskToBack(True)
                        PythonActivity.mActivity.overridePendingTransition(0, 0)
        except Exception: pass
        _install_safe_click_patch()
        self._clip_state_file = os.path.join(os.path.expanduser("~"), ".mytube_clip_once.json")
        self._last_popup_clip_url = ''
        self._dismissed_clip_url = ''
        try:
            if os.path.exists(self._clip_state_file):
                _csd = json.loads(open(self._clip_state_file, "r", encoding="utf-8").read())
                self._last_popup_clip_url = str(_csd.get("last_popup") or "")
                self._dismissed_clip_url = str(_csd.get("dismissed") or "")
        except Exception:
            pass
        self._clip_detect_popup = None
        self._url_thumbs = {}
        self._clip_detected_url = ''
        self._playlist_cancel = threading.Event()
        # --- MYTUBE_HOME_BUILD_V266_START ---
        self.title = "MyTube Downloader v32.6"
        outer_scroll = ScrollView(do_scroll_x=False, do_scroll_y=False, scroll_distance=dp(10), scroll_timeout=180, bar_width=dp(3), scroll_type=["bars", "content"])
        root = BoxLayout(orientation="vertical", size_hint_y=None, padding=[dp(16), dp(14), dp(16), dp(22)], spacing=dp(12))
        def _sync_home_scroll(*_):
            mh = float(getattr(root, "minimum_height", 0) or 0)
            sh = float(getattr(outer_scroll, "height", 0) or 0)
            root.height = max(mh, sh)
            need_scroll = mh > (sh + dp(4))
            outer_scroll.do_scroll_y = need_scroll
            if not need_scroll:
                outer_scroll.scroll_y = 1.0
        root.bind(minimum_height=_sync_home_scroll)
        outer_scroll.bind(height=_sync_home_scroll)
        outer_scroll.add_widget(root)
        self._theme_pref_file = self._resolve_theme_pref_path()
        self._theme_mode = self._load_theme_mode()
        self._accent_key = self._load_accent_key()

        # 1) Flagship Header (MyTube + subtitle on left, 3-way Theme Capsule on right)
        header_row = BoxLayout(orientation="horizontal", size_hint_y=None, height=dp(44), spacing=dp(8))
        title_col = BoxLayout(orientation="vertical", spacing=dp(1))
        self._header_title_lbl = Label(text="MyTube", size_hint_y=None, height=dp(28), font_size="24sp", bold=True, halign="left", valign="middle")
        self._header_title_lbl.bind(size=lambda w, s: setattr(w, "text_size", s))
        self._header_sub_lbl = Label(text="Media Downloader & Studio · v32.6", size_hint_y=None, height=dp(18), font_size="11.5sp", halign="left", valign="middle")
        self._header_sub_lbl.bind(size=lambda w, s: setattr(w, "text_size", s))
        title_col.add_widget(self._header_title_lbl)
        title_col.add_widget(self._header_sub_lbl)
        self.theme_switch = ThemeCapsuleSwitch(
            initial_mode=self._theme_mode,
            on_change=self._on_theme_mode_selected,
            size_hint=(None, None),
            size=(dp(112), dp(36)),
            pos_hint={"center_y": 0.5},
        )
        header_row.add_widget(title_col)
        header_row.add_widget(self.theme_switch)
        root.add_widget(header_row)

        # iOS / Phone Theme Sync Style Bar
        self._ui_style = self._load_ui_style_v274()
        self._style_bar = IosStyleBar(
            initial_style=self._ui_style,
            on_style=self._on_ui_style_selected_v274,
            on_open_themes=self._on_open_phone_themes_v274,
            size_hint_y=None,
            height=dp(32),
        )
        root.add_widget(self._style_bar)

        # Compact Accent Palette Bar
        self._accent_card = BoxLayout(orientation="horizontal", size_hint_y=None, height=dp(30), padding=[dp(12), dp(3), dp(10), dp(3)], spacing=dp(6))
        self._accent_lbl = Label(text="Accent Color", size_hint_x=None, width=dp(90), font_size="12sp", bold=True, halign="left", valign="middle")
        self._accent_lbl.bind(size=lambda w, s: setattr(w, "text_size", s))
        self.accent_bar = AccentPaletteBar(initial_accent=self._accent_key, on_change=self._on_accent_selected, size_hint=(1, 1))
        self._accent_card.add_widget(self._accent_lbl)
        self._accent_card.add_widget(self.accent_bar)
        root.add_widget(self._accent_card)

        self.overlay_btn = Button(text="Floating Popup Chalu Karo (Tap Here)", size_hint_y=None, height=0, opacity=0, disabled=True, background_color=(0.82, 0.45, 0.08, 1), font_size="13.5sp", bold=True)
        self.overlay_btn.bind(on_release=lambda *_: open_overlay_permission_settings())
        root.add_widget(self.overlay_btn)

        # 2) Quick Download Hero Card (matches native-v2 Material 3 flagship layout)
        self._hero_card = BoxLayout(orientation="vertical", size_hint_y=None, padding=[dp(14), dp(14), dp(14), dp(14)], spacing=dp(10))
        self._hero_card.bind(minimum_height=self._hero_card.setter("height"))

        hero_hdr = BoxLayout(orientation="horizontal", size_hint_y=None, height=dp(38), spacing=dp(10))
        self._hero_badge = FlagshipHeroBadge(size_hint=(None, None), size=(dp(36), dp(36)), pos_hint={"center_y": 0.5})
        hero_txt = BoxLayout(orientation="vertical", spacing=dp(1))
        self._hero_title_lbl = Label(text="Quick Download", size_hint_y=None, height=dp(21), font_size="15.5sp", bold=True, halign="left", valign="middle")
        self._hero_title_lbl.bind(size=lambda w, s: setattr(w, "text_size", s))
        self._hero_sub_lbl = Label(text="Videos, Playlists, Reels & Music HD", size_hint_y=None, height=dp(16), font_size="11.5sp", halign="left", valign="middle")
        self._hero_sub_lbl.bind(size=lambda w, s: setattr(w, "text_size", s))
        hero_txt.add_widget(self._hero_title_lbl)
        hero_txt.add_widget(self._hero_sub_lbl)
        hero_hdr.add_widget(self._hero_badge)
        hero_hdr.add_widget(hero_txt)
        self._hero_card.add_widget(hero_hdr)

        self._url_wrap = BoxLayout(orientation="vertical", size_hint_y=None, height=dp(52), padding=[dp(4), dp(2), dp(4), dp(2)])
        self.url_input = TextInput(hint_text="Paste YouTube, Reels, TeraBox or Playlist link...", multiline=True, size_hint=(1, 1), font_size="14.5sp", padding=[dp(10), dp(10)])
        self.url_input.bind(text=lambda _, v: self.on_url_text_change(v))
        self._url_wrap.add_widget(self.url_input)
        self._hero_card.add_widget(self._url_wrap)

        btn_row = BoxLayout(orientation="horizontal", spacing=dp(8), size_hint_y=None, height=dp(38))
        paste_btn = Button(text="Paste Link", font_size="13.5sp", bold=True)
        paste_btn.bind(on_release=lambda *_: self.safe_paste_link())
        clear_btn = Button(text="Clear", font_size="13.5sp", bold=True)
        clear_btn.bind(on_release=lambda *_: self.clear_link())
        btn_row.add_widget(paste_btn)
        btn_row.add_widget(clear_btn)
        self._hero_card.add_widget(btn_row)

        self.clip_banner = BoxLayout(orientation='horizontal', padding=[0, 0, 0, 0], spacing=dp(8), size_hint_y=None, height=0, opacity=0)
        self.clip_banner.disabled = True
        self.clip_lbl = Label(text='', halign='left', valign='middle', shorten=True, shorten_from='right', font_size='12sp', color=(0.75, 0.96, 0.88, 1))
        self.clip_lbl.bind(size=lambda w, s: setattr(w, 'text_size', s))
        self.clip_go_btn = Button(text='Dekho', size_hint=(None, None), width=dp(74), height=dp(32), pos_hint={'center_y': 0.5}, background_color=(0.08, 0.55, 0.42, 1), font_size='12sp', bold=True)
        self.clip_go_btn.bind(on_release=lambda *_: self.use_clipboard_banner())
        self.clip_x_btn = Button(text='X', size_hint=(None, None), width=dp(34), height=dp(32), pos_hint={'center_y': 0.5}, background_color=(0.35, 0.22, 0.22, 1), font_size='12sp', bold=True)
        self.clip_x_btn.bind(on_release=lambda *_: self.dismiss_clipboard_banner())
        self.clip_banner.add_widget(self.clip_lbl)
        self.clip_banner.add_widget(self.clip_go_btn)
        self.clip_banner.add_widget(self.clip_x_btn)
        self._hero_card.add_widget(self.clip_banner)

        self.fetch_btn = Button(text="Fetch Formats", size_hint_y=None, height=dp(48), font_size="15.5sp", bold=True)
        self.fetch_btn.bind(on_release=lambda *_: self.start_fetch_in_app())
        self._hero_card.add_widget(self.fetch_btn)
        root.add_widget(self._hero_card)

        # Dynamic Active Download Cards + Mini-Player + Quick Action Buttons
        self.dl_cards_box = BoxLayout(orientation="vertical", size_hint_y=None, height=0, opacity=0, spacing=dp(6))
        self._dl_card_widgets = {}
        root.add_widget(self.dl_cards_box)

        self.reopen_btn = Button(text="Pichhli Qualities Kholo", size_hint_y=None, height=0, opacity=0, disabled=True, background_color=(0.15, 0.5, 0.4, 1), font_size="14.5sp", bold=True)
        self.reopen_btn.bind(on_release=lambda *_: self.reopen_last_popup())
        root.add_widget(self.reopen_btn)

        self.play_btn = Button(text="Play / Media Player Kholo", size_hint_y=None, height=0, opacity=0, disabled=True, background_color=(0.1, 0.68, 0.32, 1), font_size="15sp", bold=True)
        self.play_btn.bind(on_release=lambda *_: open_downloaded_media(self.last_saved_uri, self.last_saved_mime))
        root.add_widget(self.play_btn)

        self.stop_btn = Button(text="Stop All Downloads", size_hint_y=None, height=0, opacity=0, disabled=True, background_color=(0.85, 0.15, 0.15, 1), font_size="15sp", bold=True)
        self.stop_btn.bind(on_release=lambda *_: self.cancel_playlist_queue())
        self.stop_btn.bind(on_release=lambda *_: self.stop_all_downloads())
        root.add_widget(self.stop_btn)

        self.mini_player_box = BoxLayout(orientation="horizontal", size_hint_y=None, height=0, opacity=0, padding=[dp(10), dp(4), dp(8), dp(4)], spacing=dp(8))
        self.mini_title_lbl = Label(text="Now Playing", halign="left", valign="middle", shorten=True, shorten_from="right", color=(1, 0.92, 0.80, 1), font_size="13sp", bold=True)
        self.mini_title_lbl.bind(size=lambda w, s: setattr(w, "text_size", (s[0], s[1])))
        self.mini_play_btn = Button(text="Pause", size_hint=(None, 1), width=dp(64), background_color=(0.95, 0.45, 0.08, 1), color=(1, 1, 1, 1), font_size="12sp", bold=True)
        self.mini_play_btn.bind(on_release=lambda *_: self._mini_toggle_play())
        self.mini_next_btn = Button(text="Next", size_hint=(None, 1), width=dp(56), background_color=(0.24, 0.20, 0.18, 1), color=(1, 0.85, 0.65, 1), font_size="12sp", bold=True)
        self.mini_next_btn.bind(on_release=lambda *_: self._mini_skip_next())
        self.mini_player_box.add_widget(self.mini_title_lbl)
        self.mini_player_box.add_widget(self.mini_play_btn)
        self.mini_player_box.add_widget(self.mini_next_btn)
        root.add_widget(self.mini_player_box)

        # 3) Explore Tools — Flagship 2-Column Material 3 Card Grid
        self._explore_hdr_lbl = Label(text="Explore Tools", size_hint_y=None, height=dp(24), font_size="16sp", bold=True, halign="left", valign="middle")
        self._explore_hdr_lbl.bind(size=lambda w, s: setattr(w, "text_size", s))
        root.add_widget(self._explore_hdr_lbl)

        from kivy.uix.gridlayout import GridLayout as _FlagshipGrid
        tools_grid = _FlagshipGrid(cols=2, spacing=dp(10), size_hint_y=None, row_default_height=dp(96), row_force_default=True)
        tools_grid.bind(minimum_height=tools_grid.setter("height"))
        self._tools_grid = tools_grid

        self.ym_online_btn = IosTileCard("YT Music", "Official Charts & Radio", "music", (1.0, 0.176, 0.333))
        self.ym_online_btn.bind(on_release=lambda *_: self.open_ymusic_online_hub())

        self.yt_beta_btn = IosTileCard("YouTube Hub", "Ad-Free & BG Play", "youtube", (1.0, 0.231, 0.188))
        self.yt_beta_btn.bind(on_release=lambda *_: self.open_youtube_beta_hub())

        self.browser_btn = IosTileCard("Browser Sniffer", "TeraBox, Reels & Web HD", "browser", (0.0, 0.478, 1.0))
        self.browser_btn.bind(on_release=lambda *_: open_sniffer_browser())

        self.downloads_btn = IosTileCard("My Downloads", "Library & Saved Files", "downloads", (0.204, 0.780, 0.349))
        self.downloads_btn.bind(on_release=lambda *_: self.open_downloads_library())

        # [MYTUBE_HOOK:PY_MEDIA_LIBRARY_HUB_BTN]
        self.media_lib_btn = IosTileCard("Media Library", "Audio, Video, Photo & PDF", "library", (0.345, 0.337, 0.839))
        self.media_lib_btn.bind(on_release=lambda *_: self.open_media_library_popup())

        self.studio_btn = IosTileCard("Studio Tools", "Trim, FX, Visualizer & Mix", "studio", (1.0, 0.584, 0.0))
        self.studio_btn.bind(on_release=lambda *_: self.open_studio_tools())

        self.wa_btn = IosTileCard("WhatsApp Status", "Save Photos & Videos", "whatsapp", (0.188, 0.820, 0.345))
        self.wa_btn.bind(on_release=lambda *a: self.open_whatsapp_status())

        self.locker_btn = IosTileCard("Private Locker", "AES-256 Encrypted Vault", "locker", (0.902, 0.659, 0.0))
        self.locker_btn.bind(on_release=lambda *_: self.open_private_locker())

        self.security_btn = IosTileCard("Security Lock", "Fingerprint, PIN & Pattern", "security", (0.0, 0.780, 0.745))
        self.security_btn.bind(on_release=lambda *_: self.open_security_settings())

        self.downloading_btn = IosTileCard("Downloading", "Live Active Queue", "queue", (0.196, 0.678, 0.902))
        self.downloading_btn.bind(on_release=lambda *_: self.open_downloading_tab())

        self._flagship_tiles = [
            self.ym_online_btn, self.yt_beta_btn,
            self.browser_btn, self.downloads_btn,
            self.media_lib_btn, self.studio_btn,
            self.wa_btn, self.locker_btn,
            self.security_btn, self.downloading_btn,
        ]
        for _tile in self._flagship_tiles:
            tools_grid.add_widget(_tile)
        root.add_widget(tools_grid)

        # 4) Compact Check Update utility button at bottom
        self.update_btn = Button(text="Check for Updates · v32.6", size_hint_y=None, height=dp(44), font_size="13.5sp", bold=True)
        self.update_btn.bind(on_release=lambda *_: self.check_app_update())
        root.add_widget(self.update_btn)

        # Retained hidden/reference buttons for Media Library popup & legacy guards
        self.audio_lib_btn = Button(text='Audio Library')
        self.audio_lib_btn.bind(on_release=lambda *_: self.open_device_audio_library())
        self.video_lib_btn = Button(text='Video Lib')
        self.video_lib_btn.bind(on_release=lambda *_: self.open_device_media_library('video'))
        self.image_lib_btn = Button(text='Image Lib')
        self.image_lib_btn.bind(on_release=lambda *_: self.open_device_media_library('image'))
        self.pdf_lib_btn = Button(text='PDF Lib')
        self.pdf_lib_btn.bind(on_release=lambda *_: self.open_device_media_library('pdf'))
        # [MEDIA_LIB_MERGED]
        # [MEDIA_LIB_ROW_MERGED]
        self._ml_audio_btn = self.audio_lib_btn
        self._ml_video_btn = self.video_lib_btn
        self._ml_image_btn = self.image_lib_btn
        self._ml_pdf_btn = self.pdf_lib_btn
        self.eq_sound_btn = Button(text='EQ & Sound')
        self.eq_sound_btn.bind(on_release=lambda *_: self._open_eq_sound_popup())
        # [EQ_BTN_HIDDEN]

        self.status_lbl = Label(text="", size_hint_y=None, height=0, opacity=0, font_size="12.5sp", halign="center", valign="middle")
        self.status_lbl.bind(size=self.status_lbl.setter("text_size"))
        root.add_widget(self.status_lbl)
        root.add_widget(BoxLayout(size_hint_y=None, height=dp(8)))
        # --- MYTUBE_HOME_BUILD_V266_END ---
        self._apply_ymusic_home_theme(root, paste_btn, clear_btn); self._apply_flagship_v266_theme(root, paste_btn, clear_btn); self._apply_ios_phone_theme_v274(root, paste_btn, clear_btn)
        Clock.schedule_interval(self._sync_mini_player, 1.5)
        self._live_sys_theme_watcher = Clock.schedule_interval(lambda *_: self._refresh_system_theme_if_needed(False), 0.6)
        try:
            from kivy.core.window import Window as _ThWin
            _ThWin.bind(focus=lambda _w, val: Clock.schedule_once(lambda *_: self._refresh_system_theme_if_needed(True), 0.05) if val else None)
        except Exception:
            pass
        def _prewarm_yt_beta_webview(*_):
            try:
                if ANDROID_READY and PythonActivity.mActivity is not None:
                    from jnius import autoclass as _pw_ac
                    _pw_ac('com.clipflowapps.clipflowsaver.YouTubeBetaController').prewarm(PythonActivity.mActivity)
            except Exception:
                pass
        Clock.schedule_once(_prewarm_yt_beta_webview, 4.5)
        return outer_scroll


    def open_device_audio_library(self):
        try:
            from jnius import autoclass
            PythonActivity = autoclass('org.kivy.android.PythonActivity')
            Intent = autoclass('android.content.Intent')
            LibCls = autoclass('com.clipflowapps.clipflowsaver.DeviceAudioLibraryActivity')
            act = PythonActivity.mActivity
            it = Intent(act, LibCls)
            act.startActivity(it)
        except Exception as e:
            if getattr(self, 'status_lbl', None) is not None:
                self.status_lbl.text = f"Audio Library error: {e}"


    def open_device_media_library(self, mode='video'):
        try:
            from jnius import autoclass
            PythonActivity = autoclass('org.kivy.android.PythonActivity')
            Intent = autoclass('android.content.Intent')
            LibCls = autoclass('com.clipflowapps.clipflowsaver.DeviceMediaLibrariesActivity')
            act = PythonActivity.mActivity
            it = Intent(act, LibCls)
            it.putExtra('lib_mode', str(mode))
            act.startActivity(it)
        except Exception as e:
            if getattr(self, 'status_lbl', None) is not None:
                self.status_lbl.text = f"Library error: {e}"




    def open_media_library_popup(self):
        # [MYTUBE_HOOK:PY_MEDIA_LIBRARY_HUB]
        if ANDROID_READY:
            try:
                _pa_ml = autoclass('org.kivy.android.PythonActivity').mActivity
                if _pa_ml is not None:
                    autoclass('com.clipflowapps.clipflowsaver.MediaLibrarySheet').show(_pa_ml)
                    return
            except Exception:
                pass
        from kivy.uix.popup import Popup as _MlPop
        from kivy.uix.boxlayout import BoxLayout as _MlBox
        from kivy.uix.gridlayout import GridLayout as _MlGrid
        from kivy.uix.button import Button as _MlBtn
        from kivy.uix.label import Label as _MlLbl
        from kivy.clock import Clock as _MlClk
        from kivy.metrics import dp as _ml_dp
        box = _MlBox(orientation='vertical', spacing=_ml_dp(12), padding=_ml_dp(14))
        sub = _MlLbl(text='Apni library chunein:', size_hint_y=None, height=_ml_dp(22), color=(0.74, 0.74, 0.74, 1), font_size=_ml_dp(13), halign='left', valign='middle')
        sub.bind(size=lambda w, s: setattr(w, 'text_size', s))
        box.add_widget(sub)
        grid = _MlGrid(cols=2, spacing=_ml_dp(10), size_hint_y=None, height=_ml_dp(146))
        items = [
            ('Audio Library', getattr(self, '_ml_audio_btn', None), (0.18, 0.12, 0.08, 1), (0.95, 0.48, 0.16, 0.85), (0.99, 0.62, 0.28, 1)),
            ('Video Library', getattr(self, '_ml_video_btn', None), (0.11, 0.14, 0.20, 1), (0.35, 0.60, 0.95, 0.85), (0.94, 0.96, 1.00, 1)),
            ('Image Library', getattr(self, '_ml_image_btn', None), (0.11, 0.18, 0.14, 1), (0.28, 0.78, 0.52, 0.85), (0.92, 1.00, 0.95, 1)),
            ('PDF Library',   getattr(self, '_ml_pdf_btn',   None), (0.20, 0.11, 0.12, 1), (0.92, 0.34, 0.36, 0.85), (1.00, 0.92, 0.92, 1)),
        ]
        pop = _MlPop(
            title='Media Library',
            title_size=_ml_dp(16),
            title_color=(0.98, 0.52, 0.16, 1),
            separator_color=(0.98, 0.45, 0.09, 0.55),
            content=box,
            size_hint=(0.90, None),
            height=_ml_dp(295),
            auto_dismiss=True,
        )
        def _fire(_tb):
            try:
                pop.dismiss()
            except Exception:
                pass
            if _tb is not None:
                _MlClk.schedule_once(lambda _dt: _tb.dispatch('on_release'), 0.08)
        for _lbl, _tb, _bg, _brd, _tc in items:
            _b = _MlBtn(text=_lbl, bold=True, font_size=_ml_dp(14), color=_tc, background_normal='', background_down='', background_color=(0, 0, 0, 0))
            try:
                self._ym_paint_box(_b, _bg, _brd, 12)
            except Exception:
                _b.background_color = _bg
            _b.bind(on_release=lambda _w, _t=_tb: _fire(_t))
            grid.add_widget(_b)
        box.add_widget(grid)
        _cb = _MlBtn(text='Close', size_hint_y=None, height=_ml_dp(40), bold=True, font_size=_ml_dp(13.5), color=(0.86, 0.86, 0.86, 1), background_normal='', background_down='', background_color=(0, 0, 0, 0))
        try:
            self._ym_paint_box(_cb, (0.16, 0.16, 0.16, 1), (0.35, 0.35, 0.35, 0.7), 10)
        except Exception:
            _cb.background_color = (0.2, 0.2, 0.2, 1)
        _cb.bind(on_release=lambda *_: pop.dismiss())
        box.add_widget(_cb)
        pop.open()

    def open_youtube_beta_hub(self, restore_last=False):
        return self.open_ymusic_online_hub(yt_beta=True, restore_last=restore_last)

    def open_ymusic_online_hub(self, yt_beta=False, restore_last=False):
        try:
            port = int(_YTM_SOCK_PORT or 0)
            if not port:
                if yt_beta:
                    threading.Thread(target=_start_ytm_socket_bridge, daemon=True).start()
                else:
                    port = int(_start_ytm_socket_bridge() or 0)
            if port:
                try:
                    from jnius import autoclass as _h_ac
                    _h_ac('com.clipflowapps.clipflowsaver.ProAudioPlayer').setYtmBridgePort(None, int(port))
                except Exception:
                    pass
            from jnius import autoclass
            PythonActivity = autoclass('org.kivy.android.PythonActivity')
            Intent = autoclass('android.content.Intent')
            HubCls = autoclass('com.clipflowapps.clipflowsaver.YMusicOnlineActivity')
            HubCls.setNextLaunchYouTubeMode(bool(yt_beta))
            act = PythonActivity.mActivity
            if port > 0:
                try:
                    sp = act.getSharedPreferences('mytube_audio_v94', 0)
                    sp.edit().putInt('ytm_bridge_port', int(port)).commit()
                except Exception:
                    pass
            import time as _hub_time
            _now_t = _hub_time.time()
            if _now_t - float(getattr(self, '_last_yt_hub_ts', 0.0)) < 0.65:
                return
            self._last_yt_hub_ts = _now_t
            it = Intent(act, HubCls)
            it.putExtra("yt_beta_mode", "youtube" if yt_beta else "ymusic")
            if yt_beta and restore_last:
                it.putExtra("yt_restore_last", True)
            it.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
            it.putExtra('ytm_bridge_port', int(port))
            act.startActivity(it)
        except Exception as e:
            if getattr(self, 'status_lbl', None) is not None:
                self.status_lbl.text = f"YT Music error: {e}"
    def _ym_paint_box(self, w, bg_rgba, border_rgba=None, radius_dp=12):
        if w is None:
            return
        try:
            from kivy.metrics import dp
            from kivy.graphics import Color, RoundedRectangle, Line
            rad = dp(radius_dp)
            w.canvas.before.clear()
            with w.canvas.before:
                Color(*bg_rgba)
                rr = RoundedRectangle(pos=w.pos, size=w.size, radius=[rad])
                Color(*(border_rgba if border_rgba else (0, 0, 0, 0)))
                ln = Line(rounded_rectangle=(w.x, w.y, max(1, w.width), max(1, w.height), rad), width=1.1)
            def _upd(*_):
                try:
                    rr.pos = w.pos
                    rr.size = w.size
                    ln.rounded_rectangle = (w.x, w.y, max(1, w.width), max(1, w.height), rad)
                except Exception:
                    pass
            _prev_cb = getattr(w, '_ym_upd_cb', None)
            if _prev_cb is not None:
                try: w.unbind(pos=_prev_cb, size=_prev_cb)
                except Exception: pass
            w._ym_upd_cb = _upd
            w.bind(pos=_upd, size=_upd)
        except Exception:
            pass

    # --- MYTUBE_FLAGSHIP_THEME_HOOK_START ---
    def _apply_flagship_v266_theme(self, root, paste_btn, clear_btn):
        try:
            from kivy.core.window import Window as _FW
            is_light = self._resolve_is_light_theme()
            acc_key = getattr(self, "_accent_key", "orange")
            acc = _ACCENT_MAP.get(acc_key, (0.976, 0.451, 0.086, 1.0))
            if isinstance(acc, dict):
                acc = acc.get("rgba") or (0.976, 0.451, 0.086, 1.0)
            elif isinstance(acc, (list, tuple)) and len(acc) >= 3 and isinstance(acc[2], (list, tuple)):
                acc = acc[2]
            if not (isinstance(acc, (list, tuple)) and len(acc) >= 3 and isinstance(acc[0], (int, float))):
                acc = (0.976, 0.451, 0.086, 1.0)
            acc4 = (float(acc[0]), float(acc[1]), float(acc[2]), 1.0)

            bg_page = (0.965, 0.973, 0.988, 1.0) if is_light else (0.051, 0.063, 0.090, 1.0)
            card_bg = (1.0, 1.0, 1.0, 1.0) if is_light else (0.086, 0.106, 0.149, 1.0)
            card_brd = (0.87, 0.90, 0.94, 1.0) if is_light else (0.149, 0.180, 0.247, 1.0)
            inp_bg = (0.955, 0.965, 0.985, 1.0) if is_light else (0.067, 0.086, 0.133, 1.0)
            pill_bg = (0.93, 0.95, 0.98, 1.0) if is_light else (0.125, 0.153, 0.212, 1.0)
            pri_txt = (0.06, 0.09, 0.16, 1.0) if is_light else (0.95, 0.96, 0.99, 1.0)
            sec_txt = (0.39, 0.45, 0.55, 1.0) if is_light else (0.58, 0.64, 0.72, 1.0)

            _FW.clearcolor = bg_page
            if root is not None:
                self._ym_paint_box(root, bg_page, None, 0)
            if getattr(self, "_header_title_lbl", None) is not None:
                self._header_title_lbl.color = pri_txt
            if getattr(self, "_header_sub_lbl", None) is not None:
                self._header_sub_lbl.color = sec_txt
            if getattr(self, "_explore_hdr_lbl", None) is not None:
                self._explore_hdr_lbl.color = pri_txt
            if getattr(self, "_accent_lbl", None) is not None:
                self._accent_lbl.color = sec_txt
            if getattr(self, "_accent_card", None) is not None:
                self._ym_paint_box(self._accent_card, card_bg, card_brd, 12)
            if getattr(self, "_hero_card", None) is not None:
                self._ym_paint_box(self._hero_card, card_bg, card_brd, 18)
            if getattr(self, "_hero_badge", None) is not None:
                self._hero_badge.set_style(acc4, is_light)
            if getattr(self, "_hero_title_lbl", None) is not None:
                self._hero_title_lbl.color = pri_txt
            if getattr(self, "_hero_sub_lbl", None) is not None:
                self._hero_sub_lbl.color = sec_txt
            if getattr(self, "_url_wrap", None) is not None:
                self._ym_paint_box(self._url_wrap, inp_bg, card_brd, 13)
            if getattr(self, "url_input", None) is not None:
                self.url_input.background_normal = ""
                self.url_input.background_active = ""
                self.url_input.background_color = (0, 0, 0, 0)
                self.url_input.foreground_color = pri_txt
                self.url_input.hint_text_color = sec_txt
                self.url_input.cursor_color = acc4

            self._ym_style_btn(paste_btn, pill_bg, card_brd, pri_txt, h_dp=38, radius_dp=11, f_sp=13.0)
            self._ym_style_btn(clear_btn, (0.24, 0.11, 0.12, 1.0) if not is_light else (0.99, 0.91, 0.91, 1.0),
                               (0.55, 0.22, 0.24, 0.65) if not is_light else (0.94, 0.72, 0.72, 1.0),
                               (0.98, 0.62, 0.62, 1.0) if not is_light else (0.78, 0.16, 0.18, 1.0),
                               h_dp=38, radius_dp=11, f_sp=13.0)
            self._ym_style_btn(self.fetch_btn, acc4, None, (1.0, 1.0, 1.0, 1.0), h_dp=48, radius_dp=14, f_sp=15.5)
            self._ym_style_btn(self.update_btn, card_bg, card_brd, pri_txt, h_dp=44, radius_dp=14, f_sp=13.5)

            for _t in getattr(self, "_flagship_tiles", ()):
                _t.apply_card_theme(is_light_ui=is_light, accent_rgba=acc4)

            if getattr(self, "mini_player_box", None) is not None:
                self._ym_paint_box(self.mini_player_box, card_bg, (acc4[0], acc4[1], acc4[2], 0.55), 14)
            if getattr(self, "mini_title_lbl", None) is not None:
                self.mini_title_lbl.color = pri_txt
            if getattr(self, "mini_play_btn", None) is not None:
                self._ym_style_btn(self.mini_play_btn, acc4, None, (1, 1, 1, 1), h_dp=None, radius_dp=10, f_sp=12.0)
            if getattr(self, "mini_next_btn", None) is not None:
                self._ym_style_btn(self.mini_next_btn, pill_bg, card_brd, pri_txt, h_dp=None, radius_dp=10, f_sp=12.0)
        except Exception:
            pass
    # --- MYTUBE_FLAGSHIP_THEME_HOOK_END ---

    def _ym_style_btn(self, btn, bg_rgba, border_rgba=None, txt_rgba=(0.95, 0.95, 0.95, 1), h_dp=45, radius_dp=12, f_sp=13.5):
        if btn is None:
            return
        if isinstance(btn, IosTileCard):
            return
        if isinstance(btn, FlagshipTileCard):
            btn.apply_card_theme(is_light_ui=self._resolve_is_light_theme())
            return
        try:
            from kivy.metrics import dp, sp
            btn.background_normal = ''
            btn.background_down = ''
            btn.background_disabled_normal = ''
            btn.background_color = (0, 0, 0, 0)
            btn.color = txt_rgba
            btn.bold = True
            btn.font_size = sp(f_sp)
            if h_dp is not None:
                btn.size_hint_y = None
                btn.height = dp(h_dp)
            self._ym_paint_box(btn, bg_rgba, border_rgba, radius_dp)
        except Exception:
            pass


    def _theme_pref_candidates(self):
        cands = []
        af = _get_android_files_dir()
        if af:
            cands.append(os.path.join(af, "mytube_theme_mode.json"))
        ud = str(getattr(self, "user_data_dir", "") or "").strip()
        if ud:
            cands.append(os.path.join(ud, ".mytube_theme_mode.json"))
        home = os.path.expanduser("~")
        if home and home != "~":
            cands.append(os.path.join(home, ".mytube_theme_mode.json"))
        out = []
        for p in cands:
            if p and p not in out:
                out.append(p)
        return out

    def _resolve_theme_pref_path(self):
        cands = self._theme_pref_candidates()
        return cands[0] if cands else os.path.join(os.path.expanduser("~"), ".mytube_theme_mode.json")

    def _read_theme_json_any(self):
        for p in self._theme_pref_candidates():
            try:
                if p and os.path.exists(p):
                    with open(p, "r", encoding="utf-8") as fp:
                        d = json.loads(fp.read())
                    if isinstance(d, dict):
                        return d
            except Exception:
                pass
        return {}

    def _load_theme_mode(self):
        jm, _ = _load_java_theme_prefs()
        if jm in ("dark", "system", "light"):
            self._theme_loaded_from_java = True
            return jm
        d = self._read_theme_json_any()
        m = str(d.get("mode") or "system").strip().lower()
        if m in ("dark", "system", "light"):
            if d.get("mode"):
                self._theme_loaded_from_json = True
            return m
        return "system"

    def _load_accent_key(self):
        _, ja = _load_java_theme_prefs()
        if ja in _ACCENT_MAP:
            self._accent_loaded_from_java = True
            return ja
        d = self._read_theme_json_any()
        a = str(d.get("accent") or "orange").strip().lower()
        if a in _ACCENT_MAP:
            if d.get("accent"):
                self._accent_loaded_from_json = True
            return a
        return "orange"

    def _save_theme_mode(self, mode, accent=None):
        m = str(mode or "system").strip().lower()
        if m not in ("dark", "system", "light"):
            m = "system"
        acc = str(accent or getattr(self, "_accent_key", "orange") or "orange").strip().lower()
        if acc not in _ACCENT_MAP:
            acc = "orange"
        self._theme_loaded_from_java = True
        payload = json.dumps({"mode": m, "accent": acc})
        for p in self._theme_pref_candidates():
            try:
                parent = os.path.dirname(p)
                if parent:
                    os.makedirs(parent, exist_ok=True)
                with open(p, "w", encoding="utf-8") as fp:
                    fp.write(payload)
                    fp.flush()
                    try:
                        os.fsync(fp.fileno())
                    except Exception:
                        pass
            except Exception:
                pass
        _sync_java_theme_prefs(m, acc)

    def _ui_style_pref_path_v274(self):
        base = getattr(self, "_theme_pref_file", "") or ""
        if base:
            return os.path.join(os.path.dirname(base), "mytube_ui_style_v274.json")
        return os.path.join(os.path.expanduser("~"), "mytube_ui_style_v274.json")

    def _load_ui_style_v274(self):
        try:
            p = self._ui_style_pref_path_v274()
            if os.path.isfile(p):
                d = json.loads(open(p, "r", encoding="utf-8").read())
                st = str(d.get("ui_style") or "ios").lower()
                if st in ("ios", "classic"):
                    return st
        except Exception:
            pass
        return "ios"

    def _save_ui_style_v274(self, st):
        try:
            p = self._ui_style_pref_path_v274()
            parent = os.path.dirname(p)
            if parent:
                os.makedirs(parent, exist_ok=True)
            with open(p, "w", encoding="utf-8") as fp:
                fp.write(json.dumps({"ui_style": st}))
        except Exception:
            pass

    def _on_ui_style_selected_v274(self, new_style):
        if new_style not in ("ios", "classic"):
            new_style = "ios"
        self._ui_style = new_style
        self._save_ui_style_v274(new_style)
        if getattr(self, "_theme_root", None) is not None:
            self._apply_ymusic_home_theme(self._theme_root, self._theme_paste_btn, self._theme_clear_btn)
            self._apply_flagship_v266_theme(self._theme_root, self._theme_paste_btn, self._theme_clear_btn)
            self._apply_ios_phone_theme_v274(self._theme_root, self._theme_paste_btn, self._theme_clear_btn)
        try:
            lbls = {"ios": "iOS Glass Theme Active", "phone": "Phone Theme Auto-Sync Active", "classic": "Classic Material Theme"}
            pass  # toast silenced
        except Exception:
            pass

    def _on_open_phone_themes_v274(self):
        self._ui_style = "phone"
        self._save_ui_style_v274("phone")
        if getattr(self, "_theme_root", None) is not None:
            self._apply_ymusic_home_theme(self._theme_root, self._theme_paste_btn, self._theme_clear_btn)
            self._apply_flagship_v266_theme(self._theme_root, self._theme_paste_btn, self._theme_clear_btn)
            self._apply_ios_phone_theme_v274(self._theme_root, self._theme_paste_btn, self._theme_clear_btn)
        _open_phone_themes_app_v274()

    def _ios_paint_box_v274(self, w, bg_rgba, bd_rgba=None, rad_dp=20, shadow_light=False, gloss=False):
        if w is None:
            return
        from kivy.graphics import Color, RoundedRectangle, Line
        from kivy.metrics import dp
        w._ios_box_cfg = (bg_rgba, bd_rgba, rad_dp, shadow_light, gloss)
        if not hasattr(w, "_ios_box_trig"):
            def _draw(*_):
                if getattr(self, "_ui_style", "ios") == "classic":
                    return
                cfg = getattr(w, "_ios_box_cfg", None)
                if not cfg:
                    return
                bg, bd, rad_v, sh_l, gl = cfg
                x, y = w.pos
                ww, hh = w.size
                if ww <= 2 or hh <= 2:
                    return
                r = dp(rad_v)
                w.canvas.before.clear()
                with w.canvas.before:
                    if sh_l:
                        Color(0, 0, 0, 0.040)
                        RoundedRectangle(pos=(x, y - dp(3)), size=(ww, hh), radius=[r])
                        Color(0, 0, 0, 0.025)
                        RoundedRectangle(pos=(x, y - dp(1.2)), size=(ww, hh), radius=[r])
                    Color(*bg)
                    RoundedRectangle(pos=(x, y), size=(ww, hh), radius=[r])
                    if gl:
                        Color(1, 1, 1, 0.16)
                        RoundedRectangle(pos=(x + dp(2), y + hh * 0.52), size=(ww - dp(4), hh * 0.44), radius=[r, r, dp(6), dp(6)])
                    if bd is not None:
                        Color(*bd)
                        Line(rounded_rectangle=(x + 0.5, y + 0.5, ww - 1, hh - 1, r), width=dp(0.95))
            w._ios_box_trig = Clock.create_trigger(_draw, -1)
            w.bind(pos=w._ios_box_trig, size=w._ios_box_trig)
        w._ios_box_trig()

    def _ios_style_btn_v274(self, btn, bg_rgba, bd_rgba, tx_rgba, h_dp=None, rad_dp=16, f_sp=None, shadow_light=False, gloss=False):
        if btn is None:
            return
        from kivy.metrics import dp, sp
        btn.background_normal = ""
        btn.background_down = ""
        btn.background_disabled_normal = ""
        btn.background_color = (0, 0, 0, 0)
        btn.color = tx_rgba
        btn.bold = True
        if h_dp is not None:
            btn.size_hint_y = None
            btn.height = dp(h_dp)
        if f_sp is not None:
            btn.font_size = sp(f_sp)
        self._ios_paint_box_v274(btn, bg_rgba, bd_rgba, rad_dp=rad_dp, shadow_light=shadow_light, gloss=gloss)

    def _apply_ios_phone_theme_v274(self, root, paste_btn, clear_btn):
        try:
            from kivy.core.window import Window
            from kivy.metrics import dp, sp

            style = getattr(self, "_ui_style", "ios")
            if style not in ("ios", "classic"):
                style = "ios"
                self._ui_style = "ios"
            mode = getattr(self, "_theme_mode", "system")
            is_light = self._resolve_is_light_theme(mode)
            acc_key = getattr(self, "_accent_key", "orange")
            _, acc_hex, acc_rgba, acc_tx_l, acc_soft_l, acc_soft_d = _ACCENT_MAP.get(acc_key, _ACCENT_PRESETS[0])

            ios_acc_map = {
                "orange": (1.0, 0.420, 0.0, 1.0),
                "blue": (0.0, 0.478, 1.0, 1.0),
                "green": (0.204, 0.780, 0.349, 1.0),
                "purple": (0.686, 0.322, 0.871, 1.0),
                "crimson": (1.0, 0.231, 0.188, 1.0),
            }
            phone_tint = None
            phone_src = ""
            if style == "phone":
                dyn = _read_phone_dynamic_theme_v274(is_light)
                acc_rgba = dyn["rgba"]
                acc_hex = dyn["hex"]
                phone_tint = acc_rgba
                phone_src = dyn.get("source", "Phone Theme")
                self._applied_phone_hex = acc_hex
            elif style == "ios":
                acc_rgba = ios_acc_map.get(acc_key, (0.0, 0.478, 1.0, 1.0))

            r, g, b, _ = acc_rgba

            sbar = getattr(self, "_style_bar", None)
            if sbar is not None:
                sbar.set_state(style, is_light_ui=is_light, acc_rgba=acc_rgba)

            # M3_CLEAN_HOME_V32 — Clean Material 3 Obsidian / Daylight Home UI
            tgrid = getattr(self, "_tools_grid", None)
            if tgrid is not None:
                tgrid.row_default_height = dp(96)
                tgrid.spacing = dp(10)
            _tile_h = dp(96)
            _tile_acc = ((0.35, 0.38, 0.44, 1.0) if is_light else (0.32, 0.35, 0.42, 1.0)) if style == "ios" else acc_rgba
            for _t in getattr(self, "_flagship_tiles", []):
                _t.size_hint_y = None
                _t.height = _tile_h
                if hasattr(_t, "apply_ios_theme"):
                    _t.apply_ios_theme(is_light=is_light, ui_style=style, phone_tint=phone_tint, accent_rgba=_tile_acc)
                    Clock.schedule_once(_t._redraw_trig, 0)

            if style == "classic":
                if getattr(self, "_accent_lbl", None) is not None:
                    self._accent_lbl.text = "Accent"
                if getattr(self, "_header_sub_lbl", None) is not None:
                    _cv = str(getattr(self, "title", "")).rsplit(" ", 1)[-1]
                    self._header_sub_lbl.text = "Classic Studio · " + (_cv if _cv.startswith("v") else "v27.8")
                return

            if style == "phone" and phone_tint is not None:
                win_bg = (
                    (0.952 + r * 0.024, 0.954 + g * 0.024, 0.964 + b * 0.024, 1.0)
                    if is_light
                    else (0.036 + r * 0.028, 0.040 + g * 0.028, 0.050 + b * 0.028, 1.0)
                )
                card_bg = (
                    (min(1.0, 0.980 + r * 0.020), min(1.0, 0.980 + g * 0.020), min(1.0, 0.984 + b * 0.020), 1.0)
                    if is_light
                    else (0.078 + r * 0.032, 0.084 + g * 0.032, 0.102 + b * 0.032, 1.0)
                )
                card_bd = (r, g, b, 0.12 if is_light else 0.16)
            else:
                win_bg = (0.961, 0.965, 0.976, 1.0) if is_light else (0.043, 0.047, 0.059, 1.0)
                card_bg = (1.0, 1.0, 1.0, 1.0) if is_light else (0.082, 0.090, 0.110, 1.0)
                card_bd = (0.0, 0.0, 0.0, 0.075) if is_light else (1.0, 1.0, 1.0, 0.075)

            Window.clearcolor = win_bg
            root.padding = [dp(16), dp(12), dp(16), dp(20)]
            root.spacing = dp(10)

            ver_s = str(getattr(self, "title", "")).rsplit(" ", 1)[-1]
            if not ver_s.startswith("v"):
                ver_s = "v32.6"

            hdr_lbl = getattr(self, "_header_title_lbl", None)
            if hdr_lbl is not None:
                hdr_lbl.markup = False
                hdr_lbl.text = "MyTube"
                hdr_lbl.font_size = sp(25)
                hdr_lbl.bold = True
                hdr_lbl.color = (0.05, 0.06, 0.09, 1.0) if is_light else (0.96, 0.97, 0.99, 1.0)
                hdr_lbl.height = dp(28)
            sub_lbl = getattr(self, "_header_sub_lbl", None)
            if sub_lbl is not None:
                tag_txt = f"{phone_src} Sync" if style == "phone" else "Material Studio"
                sub_lbl.text = f"{tag_txt} · {ver_s}"
                sub_lbl.color = (0.44, 0.47, 0.54, 1.0) if is_light else (0.56, 0.60, 0.68, 1.0)

            sw = getattr(self, "theme_switch", None)
            if sw is not None:
                sw._accent_rgba = acc_rgba
                sw.set_mode(mode, is_light_ui=is_light, animate=False)

            acard = getattr(self, "_accent_card", None)
            if acard is not None:
                self._ios_paint_box_v274(acard, card_bg, card_bd, rad_dp=14, shadow_light=is_light)
            albl = getattr(self, "_accent_lbl", None)
            if albl is not None:
                albl.text = "Accent"
                albl.color = (0.42, 0.44, 0.50, 1.0) if is_light else (0.58, 0.62, 0.68, 1.0)

            hcard = getattr(self, "_hero_card", None)
            if hcard is not None:
                hcard.padding = [dp(15), dp(14), dp(15), dp(15)]
                hcard.spacing = dp(10)
                self._ios_paint_box_v274(hcard, card_bg, card_bd, rad_dp=22, shadow_light=is_light)
            hbadge = getattr(self, "_hero_badge", None)
            if hbadge is not None:
                hbadge.set_style(acc_rgba, is_light)
            mpbox = getattr(self, "mini_player_box", None)
            if mpbox is not None:
                self._ios_paint_box_v274(mpbox, card_bg, (r, g, b, 0.35), rad_dp=16, shadow_light=is_light)
            mpbtn = getattr(self, "mini_play_btn", None)
            if mpbtn is not None:
                self._ios_style_btn_v274(mpbtn, acc_rgba, None, (1.0, 1.0, 1.0, 1.0), h_dp=None, rad_dp=10, f_sp=12)
            ht = getattr(self, "_hero_title_lbl", None)
            if ht is not None:
                ht.font_size = sp(16)
                ht.color = (0.05, 0.06, 0.09, 1.0) if is_light else (0.96, 0.97, 0.99, 1.0)
            hs = getattr(self, "_hero_sub_lbl", None)
            if hs is not None:
                hs.color = (0.46, 0.49, 0.55, 1.0) if is_light else (0.56, 0.60, 0.68, 1.0)

            uwrap = getattr(self, "_url_wrap", None)
            u_bg = (0.945, 0.952, 0.966, 1.0) if is_light else (0.051, 0.059, 0.075, 1.0)
            u_bd = (0.0, 0.0, 0.0, 0.085) if is_light else (1.0, 1.0, 1.0, 0.095)
            if uwrap is not None:
                self._ios_paint_box_v274(uwrap, u_bg, u_bd, rad_dp=14)
            uin = getattr(self, "url_input", None)
            if uin is not None:
                uin.background_normal = ""
                uin.background_active = ""
                uin.background_color = (0, 0, 0, 0)
                uin.foreground_color = (0.05, 0.06, 0.09, 1.0) if is_light else (0.96, 0.97, 0.99, 1.0)
                uin.hint_text_color = (0.52, 0.55, 0.62, 1.0) if is_light else (0.48, 0.52, 0.60, 1.0)
                uin.cursor_color = acc_rgba
                uin.padding = [dp(12), dp(10), dp(12), dp(9)]

            paste_bg = (r, g, b, 0.11 if is_light else 0.16)
            paste_bd = (r, g, b, 0.22 if is_light else 0.26)
            paste_tx = (r * 0.82, g * 0.82, b * 0.82, 1.0) if is_light else (min(1.0, r + 0.30), min(1.0, g + 0.30), min(1.0, b + 0.30), 1.0)
            self._ios_style_btn_v274(paste_btn, paste_bg, paste_bd, paste_tx, h_dp=38, rad_dp=12, f_sp=13.2)

            clr_bg = (0.0, 0.0, 0.0, 0.045) if is_light else (1.0, 1.0, 1.0, 0.055)
            clr_bd = (0.0, 0.0, 0.0, 0.08) if is_light else (1.0, 1.0, 1.0, 0.085)
            clr_tx = (0.82, 0.22, 0.20, 1.0) if is_light else (0.92, 0.50, 0.48, 1.0)
            self._ios_style_btn_v274(clear_btn, clr_bg, clr_bd, clr_tx, h_dp=38, rad_dp=12, f_sp=13.2)

            self._ios_style_btn_v274(
                getattr(self, "fetch_btn", None),
                acc_rgba, None, (1.0, 1.0, 1.0, 1.0),
                h_dp=46, rad_dp=14, f_sp=15, shadow_light=is_light, gloss=False
            )

            ehdr = getattr(self, "_explore_hdr_lbl", None)
            if ehdr is not None:
                ehdr.font_size = sp(16.5)
                ehdr.color = (0.05, 0.06, 0.09, 1.0) if is_light else (0.94, 0.96, 0.99, 1.0)

            upd_tx = (0.36, 0.40, 0.48, 1.0) if is_light else (0.72, 0.76, 0.84, 1.0)
            self._ios_style_btn_v274(
                getattr(self, "update_btn", None),
                card_bg, card_bd, upd_tx,
                h_dp=42, rad_dp=14, f_sp=13.5, shadow_light=is_light
            )
        except Exception:
            pass

    def _on_accent_selected(self, new_accent):
        if new_accent not in _ACCENT_MAP:
            new_accent = "orange"
        self._accent_key = new_accent
        self._save_theme_mode(getattr(self, "_theme_mode", "system"), new_accent)
        if getattr(self, "_theme_root", None) is not None:
            self._apply_ymusic_home_theme(self._theme_root, self._theme_paste_btn, self._theme_clear_btn); self._apply_flagship_v266_theme(self._theme_root, self._theme_paste_btn, self._theme_clear_btn); self._apply_ios_phone_theme_v274(self._theme_root, self._theme_paste_btn, self._theme_clear_btn)
        try:
            names = {"orange": "Sunset Orange", "blue": "Google Blue", "green": "Emerald Green", "purple": "Royal Purple", "crimson": "Crimson Red"}
            pass  # toast silenced
        except Exception:
            pass

    def _resolve_is_light_theme(self, mode=None):
        m = mode or getattr(self, "_theme_mode", "system")
        if m == "light":
            return True
        if m == "dark":
            return False
        return not _is_android_system_dark()

    def _on_theme_mode_selected(self, new_mode):
        if new_mode not in ("dark", "system", "light"):
            new_mode = "system"
        self._theme_mode = new_mode
        self._save_theme_mode(new_mode)
        if getattr(self, "_theme_root", None) is not None:
            self._apply_ymusic_home_theme(self._theme_root, self._theme_paste_btn, self._theme_clear_btn); self._apply_flagship_v266_theme(self._theme_root, self._theme_paste_btn, self._theme_clear_btn); self._apply_ios_phone_theme_v274(self._theme_root, self._theme_paste_btn, self._theme_clear_btn)
        try:
            lbl = {"dark": "Dark Mode", "system": "System Mode", "light": "Light Mode"}[new_mode]
            pass  # toast silenced
        except Exception:
            pass

    def _refresh_system_theme_if_needed(self, force=False):
        try:
            if (not force) and getattr(self, "_app_in_bg", False):
                return
            mode = getattr(self, "_theme_mode", "system")
            style = getattr(self, "_ui_style", "ios")
            cur_light = self._resolve_is_light_theme(mode)
            need_upd = (mode == "system" and cur_light != getattr(self, "_applied_is_light", None))
            if (not need_upd) and style == "phone" and force:
                dyn = _read_phone_dynamic_theme_v274(cur_light)
                if dyn.get("hex") != getattr(self, "_applied_phone_hex", None):
                    need_upd = True
            if need_upd and getattr(self, "_theme_root", None) is not None:
                self._apply_ymusic_home_theme(self._theme_root, self._theme_paste_btn, self._theme_clear_btn)
                self._apply_flagship_v266_theme(self._theme_root, self._theme_paste_btn, self._theme_clear_btn)
                self._apply_ios_phone_theme_v274(self._theme_root, self._theme_paste_btn, self._theme_clear_btn)
                try:
                    from kivy.core.window import Window
                    Window.canvas.ask_update()
                except Exception:
                    pass
        except Exception:
            pass

    def _apply_ymusic_home_theme(self, root, paste_btn, clear_btn):
        try:
            from kivy.core.window import Window
            from kivy.metrics import dp, sp
            from kivy.uix.textinput import TextInput
            from kivy.uix.label import Label

            self._theme_root = root
            self._theme_paste_btn = paste_btn
            self._theme_clear_btn = clear_btn

            mode = getattr(self, "_theme_mode", "system")
            is_light = self._resolve_is_light_theme(mode)
            self._applied_is_light = is_light
            acc_key = getattr(self, "_accent_key", "orange")
            _, acc_hex, acc_rgba, acc_tx_l, acc_soft_l, acc_soft_d = _ACCENT_MAP.get(acc_key, _ACCENT_PRESETS[0])
            _sync_android_system_bars(is_light)
            if getattr(self, '_theme_loaded_from_java', False) or getattr(self, '_accent_loaded_from_json', False) or getattr(self, '_theme_loaded_from_json', False):
                _sync_java_theme_prefs(mode, acc_key)

            Window.clearcolor = (0.961, 0.965, 0.980, 1) if is_light else (0.078, 0.078, 0.078, 1)
            root.padding = [dp(14), dp(14), dp(14), dp(16)]
            root.spacing = dp(6.5)

            ver_s = str(getattr(self, "title", "")).rsplit(" ", 1)[-1]
            if not ver_s.startswith("v"):
                ver_s = "v32.6"

            hdr_lbl = getattr(self, "_header_title_lbl", None)
            if hdr_lbl is None:
                for ch in list(root.children):
                    if isinstance(ch, Label) and "MyTube" in getattr(ch, "text", ""):
                        hdr_lbl = ch
                        break
            if hdr_lbl is not None:
                hdr_lbl.text = f'[b][color={acc_hex}]>[/color]  MyTube[/b]  [size=13sp][color={acc_hex}]{ver_s}[/color][/size]'
                hdr_lbl.markup = True
                hdr_lbl.font_size = sp(21)
                hdr_lbl.color = (0.10, 0.11, 0.15, 1) if is_light else (0.98, 0.98, 0.98, 1)
                hdr_lbl.halign = "left"
                hdr_lbl.valign = "middle"
                hdr_lbl.size_hint_y = None
                hdr_lbl.height = dp(38)
                hdr_lbl.bind(size=lambda w, s: setattr(w, "text_size", s))

            sw = getattr(self, "theme_switch", None)
            if sw is not None:
                sw._accent_rgba = acc_rgba
                sw.set_mode(mode, is_light_ui=is_light, animate=False)
            if getattr(self, "accent_bar", None) is not None:
                self.accent_bar.set_state(acc_key, is_light_ui=is_light)
            if getattr(self, "_accent_lbl", None) is not None:
                self._accent_lbl.color = (0.36, 0.40, 0.48, 1) if is_light else (0.58, 0.60, 0.66, 1)

            for ch in list(root.children):
                if isinstance(ch, TextInput):
                    ch.background_normal = ""
                    ch.background_active = ""
                    if is_light:
                        ch.background_color = (1.0, 1.0, 1.0, 1)
                        ch.foreground_color = (0.10, 0.11, 0.15, 1)
                        ch.hint_text_color = (0.45, 0.48, 0.54, 1)
                    else:
                        ch.background_color = (0.125, 0.125, 0.125, 1)
                        ch.foreground_color = (0.96, 0.96, 0.96, 1)
                        ch.hint_text_color = (0.56, 0.56, 0.60, 1)
                    ch.cursor_color = acc_rgba
                    ch.font_size = sp(14)
                    ch.padding = [dp(12), dp(10), dp(12), dp(10)]
                    break

            orange_bg = acc_rgba
            if is_light:
                card_bg = (1.0, 1.0, 1.0, 1)
                card_bd = (0.84, 0.86, 0.90, 1)
                card_tx = (0.12, 0.14, 0.18, 1)
                sub_tx  = (0.20, 0.23, 0.29, 1)
                orange_bd = (acc_rgba[0], acc_rgba[1], acc_rgba[2], 0.62)
                orange_soft = acc_soft_l
                orange_tx = acc_tx_l

                self._ym_style_btn(paste_btn, card_bg, card_bd, card_tx, h_dp=40, radius_dp=18, f_sp=13)
                self._ym_style_btn(clear_btn, (1.0, 0.94, 0.94, 1), (0.94, 0.72, 0.72, 1), (0.76, 0.16, 0.16, 1), h_dp=40, radius_dp=18, f_sp=13)

                if getattr(self, "clip_banner", None) is not None:
                    self._ym_paint_box(self.clip_banner, orange_soft, orange_bd, radius_dp=10)
                    if getattr(self, "clip_lbl", None) is not None:
                        self.clip_lbl.color = (0.20, 0.14, 0.10, 1)
                    self._ym_style_btn(getattr(self, "clip_go_btn", None), orange_bg, None, (1, 1, 1, 1), h_dp=32, radius_dp=14, f_sp=12)
                    self._ym_style_btn(getattr(self, "clip_x_btn", None), (0.90, 0.91, 0.94, 1), None, (0.25, 0.27, 0.32, 1), h_dp=32, radius_dp=14, f_sp=12)
                    if getattr(self, "clip_go_btn", None) is not None: self.clip_go_btn.pos_hint = {"center_y": 0.5}
                    if getattr(self, "clip_x_btn", None) is not None: self.clip_x_btn.pos_hint = {"center_y": 0.5}

                self._ym_style_btn(getattr(self, "fetch_btn", None), orange_bg, None, (1, 1, 1, 1), h_dp=46, radius_dp=14, f_sp=15)
                self._ym_style_btn(getattr(self, "ym_online_btn", None), orange_soft, (acc_rgba[0], acc_rgba[1], acc_rgba[2], 0.78), orange_tx, h_dp=45, radius_dp=14, f_sp=14)
                self._ym_style_btn(getattr(self, "yt_beta_btn", None), (1.0, 0.93, 0.93, 1), (0.88, 0.24, 0.24, 0.80), (0.78, 0.12, 0.12, 1), h_dp=45, radius_dp=12, f_sp=14)
                self._ym_style_btn(getattr(self, "browser_btn", None), card_bg, card_bd, card_tx, h_dp=45, radius_dp=13, f_sp=13.5)
                self._ym_style_btn(getattr(self, "wa_btn", None), card_bg, card_bd, card_tx, h_dp=45, radius_dp=13, f_sp=13.5)
                self._ym_style_btn(getattr(self, "media_lib_btn", None), orange_soft, orange_bd, orange_tx, h_dp=45, radius_dp=14, f_sp=12.5)
                self._ym_style_btn(getattr(self, "audio_lib_btn", None), orange_soft, orange_bd, orange_tx, h_dp=45, radius_dp=13, f_sp=13.5)
                self._ym_style_btn(getattr(self, "video_lib_btn", None), card_bg, orange_bd, card_tx, h_dp=44, radius_dp=13, f_sp=13)
                self._ym_style_btn(getattr(self, "image_lib_btn", None), card_bg, orange_bd, card_tx, h_dp=44, radius_dp=13, f_sp=13)
                self._ym_style_btn(getattr(self, "pdf_lib_btn", None), card_bg, orange_bd, card_tx, h_dp=44, radius_dp=13, f_sp=13)
                self._ym_style_btn(getattr(self, "downloads_btn", None), orange_soft, orange_bd, orange_tx, h_dp=44, radius_dp=13, f_sp=13.5)
                self._ym_style_btn(getattr(self, "update_btn", None), card_bg, card_bd, sub_tx, h_dp=45, radius_dp=13, f_sp=13)
                self._ym_style_btn(getattr(self, "studio_btn", None), card_bg, card_bd, sub_tx, h_dp=45, radius_dp=13, f_sp=13)
                self._ym_style_btn(getattr(self, "locker_btn", None), card_bg, card_bd, card_tx, h_dp=45, radius_dp=13, f_sp=13)
                self._ym_style_btn(getattr(self, "security_btn", None), (0.91, 0.98, 0.95, 1), (0.16, 0.58, 0.42, 0.55), (0.08, 0.40, 0.28, 1), h_dp=45, radius_dp=13, f_sp=13)
                self._ym_style_btn(getattr(self, "downloading_btn", None), orange_soft, orange_bd, orange_tx, h_dp=44, radius_dp=13, f_sp=13.5)

                self._ym_style_btn(getattr(self, "reopen_btn", None), orange_soft, orange_bd, orange_tx, h_dp=None, radius_dp=12, f_sp=13)
                self._ym_style_btn(getattr(self, "play_btn", None), orange_soft, orange_bd, orange_tx, h_dp=None, radius_dp=12, f_sp=13)
                self._ym_style_btn(getattr(self, "stop_btn", None), (1.0, 0.92, 0.92, 1), (0.85, 0.24, 0.24, 0.65), (0.76, 0.14, 0.14, 1), h_dp=None, radius_dp=12, f_sp=13)

                if getattr(self, "mini_title_lbl", None) is not None:
                    self.mini_title_lbl.color = (0.14, 0.16, 0.20, 1)
                if getattr(self, "mini_next_btn", None) is not None:
                    self.mini_next_btn.background_color = (0.90, 0.92, 0.95, 1)
                    self.mini_next_btn.color = (0.18, 0.20, 0.26, 1)

                st = getattr(self, "status_lbl", None)
                if st is not None:
                    st.color = (0.28, 0.31, 0.38, 1)
                    st.font_size = sp(12.5)
                    st.padding = [dp(12), dp(8)]
                    self._ym_paint_box(st, card_bg, card_bd, radius_dp=12)
            else:
                card_bg = (0.125, 0.125, 0.125, 1)
                card_bd = (0.22, 0.22, 0.22, 1)
                orange_bd = (acc_rgba[0], acc_rgba[1], acc_rgba[2], 0.52)

                self._ym_style_btn(paste_btn, (0.16, 0.16, 0.16, 1), card_bd, (0.95, 0.95, 0.95, 1), h_dp=40, radius_dp=18, f_sp=13)
                self._ym_style_btn(clear_btn, (0.19, 0.13, 0.13, 1), (0.42, 0.20, 0.20, 1), (0.96, 0.65, 0.65, 1), h_dp=40, radius_dp=18, f_sp=13)

                if getattr(self, "clip_banner", None) is not None:
                    self._ym_paint_box(self.clip_banner, (0.16, 0.13, 0.10, 1), orange_bd, radius_dp=10)
                    if getattr(self, "clip_lbl", None) is not None:
                        self.clip_lbl.color = (0.75, 0.96, 0.88, 1)
                    self._ym_style_btn(getattr(self, "clip_go_btn", None), orange_bg, None, (1, 1, 1, 1), h_dp=32, radius_dp=14, f_sp=12)
                    self._ym_style_btn(getattr(self, "clip_x_btn", None), (0.22, 0.22, 0.22, 1), None, (0.85, 0.85, 0.85, 1), h_dp=32, radius_dp=14, f_sp=12)
                    if getattr(self, "clip_go_btn", None) is not None: self.clip_go_btn.pos_hint = {"center_y": 0.5}
                    if getattr(self, "clip_x_btn", None) is not None: self.clip_x_btn.pos_hint = {"center_y": 0.5}

                self._ym_style_btn(getattr(self, "fetch_btn", None), orange_bg, None, (1, 1, 1, 1), h_dp=46, radius_dp=14, f_sp=15)
                self._ym_style_btn(getattr(self, "ym_online_btn", None), acc_soft_d, (acc_rgba[0], acc_rgba[1], acc_rgba[2], 0.75), acc_rgba, h_dp=45, radius_dp=14, f_sp=14)
                self._ym_style_btn(getattr(self, "yt_beta_btn", None), (0.16, 0.08, 0.08, 1), (0.85, 0.22, 0.22, 0.85), (1, 1, 1, 1), h_dp=45, radius_dp=12, f_sp=14)
                self._ym_style_btn(getattr(self, "browser_btn", None), card_bg, card_bd, (0.95, 0.95, 0.95, 1), h_dp=45, radius_dp=13, f_sp=13.5)
                self._ym_style_btn(getattr(self, "wa_btn", None), card_bg, card_bd, (0.95, 0.95, 0.95, 1), h_dp=45, radius_dp=13, f_sp=13.5)
                self._ym_style_btn(getattr(self, "media_lib_btn", None), acc_soft_d, (acc_rgba[0], acc_rgba[1], acc_rgba[2], 0.65), acc_rgba, h_dp=45, radius_dp=14, f_sp=12.5)
                self._ym_style_btn(getattr(self, "audio_lib_btn", None), acc_soft_d, orange_bd, acc_rgba, h_dp=45, radius_dp=13, f_sp=13.5)
                self._ym_style_btn(getattr(self, "video_lib_btn", None), card_bg, orange_bd, (0.95, 0.95, 0.95, 1), h_dp=44, radius_dp=13, f_sp=13)
                self._ym_style_btn(getattr(self, "image_lib_btn", None), card_bg, orange_bd, (0.95, 0.95, 0.95, 1), h_dp=44, radius_dp=13, f_sp=13)
                self._ym_style_btn(getattr(self, "pdf_lib_btn", None), card_bg, orange_bd, (0.95, 0.95, 0.95, 1), h_dp=44, radius_dp=13, f_sp=13)
                self._ym_style_btn(getattr(self, "downloads_btn", None), acc_soft_d, orange_bd, acc_rgba, h_dp=44, radius_dp=13, f_sp=13.5)
                self._ym_style_btn(getattr(self, "update_btn", None), card_bg, card_bd, (0.88, 0.88, 0.88, 1), h_dp=45, radius_dp=13, f_sp=13)
                self._ym_style_btn(getattr(self, "studio_btn", None), card_bg, card_bd, (0.88, 0.88, 0.88, 1), h_dp=45, radius_dp=13, f_sp=13)
                self._ym_style_btn(getattr(self, "locker_btn", None), card_bg, card_bd, (0.95, 0.95, 0.95, 1), h_dp=45, radius_dp=13, f_sp=13)
                self._ym_style_btn(getattr(self, "security_btn", None), (0.10, 0.19, 0.16, 1), (0.18, 0.50, 0.38, 0.70), (0.78, 0.97, 0.88, 1), h_dp=45, radius_dp=13, f_sp=13)
                self._ym_style_btn(getattr(self, "downloading_btn", None), acc_soft_d, orange_bd, acc_rgba, h_dp=44, radius_dp=13, f_sp=13.5)

                self._ym_style_btn(getattr(self, "reopen_btn", None), (0.16, 0.14, 0.12, 1), orange_bd, orange_bg, h_dp=None, radius_dp=12, f_sp=13)
                self._ym_style_btn(getattr(self, "play_btn", None), (0.16, 0.14, 0.12, 1), orange_bd, orange_bg, h_dp=None, radius_dp=12, f_sp=13)
                self._ym_style_btn(getattr(self, "stop_btn", None), (0.25, 0.11, 0.11, 1), (0.65, 0.20, 0.20, 1), (0.98, 0.72, 0.72, 1), h_dp=None, radius_dp=12, f_sp=13)

                if getattr(self, "mini_title_lbl", None) is not None:
                    self.mini_title_lbl.color = (1, 0.92, 0.80, 1)
                if getattr(self, "mini_next_btn", None) is not None:
                    self.mini_next_btn.background_color = (0.24, 0.20, 0.18, 1)
                    self.mini_next_btn.color = (1, 0.85, 0.65, 1)

                st = getattr(self, "status_lbl", None)
                if st is not None:
                    st.color = (0.74, 0.74, 0.76, 1)
                    st.font_size = sp(12.5)
                    st.padding = [dp(12), dp(8)]
                    self._ym_paint_box(st, (0.11, 0.11, 0.11, 1), (0.19, 0.19, 0.19, 1), radius_dp=12)
            for _cid, _cw in list(getattr(self, "_dl_card_widgets", {}).items()):
                try:
                    _cw.update_state(_cw._title, _cw._status, is_light_ui=is_light, accent_rgba=acc_rgba)
                except Exception:
                    pass
        except Exception as _ym_e:
            print("YMusic theme fallback:", _ym_e)


    def on_url_text_change(self, val): self.last_url = val.strip(); self.save_app_state()

    def update_overlay_button(self):
        if not ANDROID_READY: return
        if can_draw_overlays():
            self.overlay_btn.height = 0; self.overlay_btn.opacity = 0; self.overlay_btn.disabled = True
        else:
            self.overlay_btn.height = dp(44); self.overlay_btn.opacity = 1; self.overlay_btn.disabled = False

    def cancel_single_download(self, job_id):
        title_s = ""
        with self._jobs_lock:
            j = self.active_jobs.get(job_id)
            if j is not None:
                title_s = str(j.get("title") or "")
                j["status"] = "Cancelling..."
                try:
                    j["cancel_event"].set()
                except Exception:
                    pass
        if BRIDGE_READY and ShareBridge is not None:
            try:
                ShareBridge.requestCancelJob(int(job_id))
            except Exception:
                pass
        if title_s:
            try:
                show_toast(f"Stopping: {title_s[:28]}")
            except Exception:
                pass
        self.refresh_multi_dl_ui()

    def _consume_open_dl_intent(self, intent):
        if intent is None:
            return False
        try:
            act_s = str(intent.getAction() or "")
            data_s = str(intent.getDataString() or "")
            has_flag = bool(intent.getBooleanExtra("mytube_open_downloads_progress", False))
            is_dl = (
                act_s == "com.clipflowapps.clipflowsaver.ACTION_OPEN_DL_PROGRESS"
                or data_s.startswith("mytube://open-downloads")
                or has_flag
            )
            if not is_dl:
                return False
            ts = 0
            try:
                ts = int(intent.getLongExtra("mytube_open_dl_ts", 0) or 0)
            except Exception:
                ts = 0
            try:
                intent.removeExtra("mytube_open_downloads_progress")
                intent.removeExtra("mytube_open_dl_ts")
                if act_s == "com.clipflowapps.clipflowsaver.ACTION_OPEN_DL_PROGRESS":
                    intent.setAction("")
                if data_s.startswith("mytube://open-downloads"):
                    intent.setData(None)
            except Exception:
                pass
            if ts and ts == getattr(self, "_last_open_dl_ts", -1):
                return True
            if ts:
                self._last_open_dl_ts = ts
            self._open_dl_pop_pending = True
            Clock.schedule_once(lambda *_: self._flush_open_dl_popup(), 0.22)
            Clock.schedule_once(lambda *_: self._flush_open_dl_popup(), 0.75)
            return True
        except Exception:
            return False

    def _flush_open_dl_popup(self):
        if not getattr(self, "_open_dl_pop_pending", False):
            return
        self._open_dl_pop_pending = False
        self.show_live_downloads_popup()

    def _get_dl_progress_snap(self):
        snap = []
        try:
            with self._jobs_lock:
                snap = [(jid, str(j.get("title") or "Downloading..."), str(j.get("status") or "Starting...")) for jid, j in self.active_jobs.items()]
        except Exception:
            snap = []
        if not snap and ANDROID_READY:
            try:
                svc = autoclass("com.clipflowapps.clipflowsaver.DownloadKeepAliveService")
                raw = str(svc.getActiveJobsJson() or "[]")
                arr = json.loads(raw)
                if isinstance(arr, list):
                    for it in arr:
                        if isinstance(it, dict):
                            snap.append((int(it.get("id", 0)), str(it.get("title") or "Downloading..."), str(it.get("status") or "Downloading...")))
            except Exception:
                pass
        return snap

    def _tick_live_dl_popup(self, dt=0):
        if not getattr(self, "_live_dl_popup_open", False):
            ev = getattr(self, "_live_dl_pop_ev", None)
            if ev is not None:
                try: ev.cancel()
                except Exception: pass
                self._live_dl_pop_ev = None
            return False
        try:
            snap = self._get_dl_progress_snap()
            is_light = bool(getattr(self, "_applied_is_light", False))
            ak = getattr(self, "_accent_key", "orange")
            ac = _ACCENT_MAP.get(ak, _ACCENT_PRESETS[0])[2] if "_ACCENT_MAP" in globals() else (0.976, 0.451, 0.086, 1.0)
            self._sync_live_dl_popup(snap, is_light, ac)
        except Exception:
            pass
        return True

    def _sync_live_dl_popup(self, snap, is_light, acc_rgba):
        pop = getattr(self, "_live_dl_popup", None)
        if pop is None or not getattr(self, "_live_dl_popup_open", False):
            return
        box = getattr(self, "_live_dl_pop_box", None)
        cmap = getattr(self, "_live_dl_pop_cards", None)
        empty_lbl = getattr(self, "_live_dl_pop_empty", None)
        stop_all_btn = getattr(self, "_live_dl_pop_stop_btn", None)
        if box is None or cmap is None:
            return
        cnt = len(snap)
        if empty_lbl is not None:
            empty_lbl.height = 0 if cnt > 0 else dp(56)
            empty_lbl.opacity = 0 if cnt > 0 else 1
        if stop_all_btn is not None:
            stop_all_btn.text = f"Stop All Downloads ({cnt})" if cnt > 1 else "Stop Download"
            stop_all_btn.height = dp(42) if cnt > 0 else 0
            stop_all_btn.opacity = 1 if cnt > 0 else 0
            stop_all_btn.disabled = (cnt == 0)
        active_ids = [jid for jid, _, _ in snap]
        if list(cmap.keys()) != active_ids:
            box.clear_widgets()
            cmap.clear()
            for jid, t, st in snap:
                card = LiveDownloadCard(
                    jid, t, st,
                    is_light_ui=is_light,
                    accent_rgba=acc_rgba,
                    on_cancel=self.cancel_single_download,
                    size_hint_y=None,
                    height=dp(60),
                )
                cmap[jid] = card
                box.add_widget(card)
        else:
            for jid, t, st in snap:
                cmap[jid].update_state(t, st, is_light_ui=is_light, accent_rgba=acc_rgba)
        n_sh = len(snap)
        box.height = n_sh * dp(60) + max(0, n_sh - 1) * dp(6)

    def show_live_downloads_popup(self):
        try:
            old_pop = getattr(self, "_live_dl_popup", None)
            if old_pop is not None and getattr(self, "_live_dl_popup_open", False):
                self._tick_live_dl_popup()
                return
            root_p = BoxLayout(orientation="vertical", spacing=dp(8), padding=[dp(10), dp(10), dp(10), dp(10)])
            empty_lbl = Label(
                text="Abhi koi download chal nahi raha hai.",
                size_hint_y=None, height=dp(56), font_size="14sp",
                halign="center", valign="middle"
            )
            empty_lbl.bind(size=lambda w, s: setattr(w, "text_size", s))
            root_p.add_widget(empty_lbl)

            sc = ScrollView(do_scroll_x=False, do_scroll_y=True, bar_width=dp(4))
            list_box = BoxLayout(orientation="vertical", size_hint_y=None, height=0, spacing=dp(6), pos_hint={"top": 1})
            sc.add_widget(list_box)
            root_p.add_widget(sc)

            stop_all_btn = Button(
                text="Stop All Downloads", size_hint_y=None, height=0, opacity=0, disabled=True,
                background_color=(0.78, 0.16, 0.16, 1), font_size="14sp", bold=True
            )
            def _stop_all(*_):
                if hasattr(self, "cancel_playlist_queue"):
                    self.cancel_playlist_queue()
                if hasattr(self, "stop_all_downloads"):
                    self.stop_all_downloads()
                elif hasattr(self, "cancel_all_downloads"):
                    self.cancel_all_downloads()
            stop_all_btn.bind(on_release=_stop_all)
            root_p.add_widget(stop_all_btn)

            btn_row = BoxLayout(orientation="horizontal", size_hint_y=None, height=dp(44), spacing=dp(8))
            open_dl_btn = Button(text="My Downloads", background_color=(0.12, 0.42, 0.62, 1), font_size="14sp", bold=True)
            close_btn = Button(text="Band Karo", background_color=(0.24, 0.28, 0.34, 1), font_size="14sp")
            btn_row.add_widget(open_dl_btn)
            btn_row.add_widget(close_btn)
            root_p.add_widget(btn_row)

            pop = Popup(title="Active Downloads (Live Progress)", content=root_p, size_hint=(0.94, 0.62), auto_dismiss=True)
            open_dl_btn.bind(on_release=lambda *_: (pop.dismiss(), self.open_downloads_library()))
            close_btn.bind(on_release=pop.dismiss)
            def _on_pop_dismiss(*_):
                self._live_dl_popup_open = False
                ev = getattr(self, "_live_dl_pop_ev", None)
                if ev is not None:
                    try: ev.cancel()
                    except Exception: pass
                    self._live_dl_pop_ev = None
            pop.bind(on_dismiss=_on_pop_dismiss)

            self._live_dl_popup = pop
            self._live_dl_popup_open = True
            self._live_dl_pop_box = list_box
            self._live_dl_pop_cards = {}
            self._live_dl_pop_empty = empty_lbl
            self._live_dl_pop_stop_btn = stop_all_btn

            snap = self._get_dl_progress_snap()
            is_light = bool(getattr(self, "_applied_is_light", False))
            ak = getattr(self, "_accent_key", "orange")
            ac = _ACCENT_MAP.get(ak, _ACCENT_PRESETS[0])[2] if "_ACCENT_MAP" in globals() else (0.976, 0.451, 0.086, 1.0)
            self._sync_live_dl_popup(snap, is_light, ac)
            pop.open()
            old_ev = getattr(self, "_live_dl_pop_ev", None)
            if old_ev is not None:
                try: old_ev.cancel()
                except Exception: pass
            self._live_dl_pop_ev = Clock.schedule_interval(self._tick_live_dl_popup, 0.6)
        except Exception as _dl_pop_err:
            print("show_live_downloads_popup error:", _dl_pop_err)
            try: show_toast(f"Download popup error: {_dl_pop_err}")
            except Exception: pass

    def refresh_multi_dl_ui(self, fallback_msg=None):
        with self._jobs_lock: snap = [(jid, j["title"], j["status"]) for jid, j in self.active_jobs.items()]
        cnt = len(snap)
        if cnt > 0:
            fg_title = f"MyTube: {cnt} Download chal raha hai" if cnt == 1 else f"MyTube: {cnt} Downloads chal rahe hain"
            update_fg_download_notification(fg_title, snap[0][1][:45] if cnt == 1 else "Alag-alag notification mein progress dekho", progress=0, show_stop=True)
        def _ui(*_):
            is_light = bool(getattr(self, "_applied_is_light", False))
            acc_key = getattr(self, "_accent_key", "orange")
            acc_rgba = _ACCENT_MAP.get(acc_key, _ACCENT_PRESETS[0])[2] if "_ACCENT_MAP" in globals() else (0.976, 0.451, 0.086, 1.0)
            box = getattr(self, "dl_cards_box", None)
            cmap = getattr(self, "_dl_card_widgets", None)
            try:
                self._sync_live_dl_popup(snap, is_light, acc_rgba)
            except Exception:
                pass
            if cnt > 0:
                try:
                    if getattr(self, "downloading_btn", None) is not None:
                        self.downloading_btn.text = f"Downloading ({cnt})"
                except Exception: pass
                self.stop_btn.text = f"Stop All Downloads ({cnt})" if cnt > 1 else "Stop Download"
                self.stop_btn.height = dp(44); self.stop_btn.opacity = 1; self.stop_btn.disabled = False
                shown = snap[:3]
                if box is not None and cmap is not None:
                    active_ids = [jid for jid, _, _ in shown]
                    if list(cmap.keys()) != active_ids:
                        box.clear_widgets()
                        cmap.clear()
                        for jid, t, st in shown:
                            card = LiveDownloadCard(
                                jid, t, st,
                                is_light_ui=is_light,
                                accent_rgba=acc_rgba,
                                on_cancel=self.cancel_single_download,
                                size_hint_y=None,
                                height=dp(60),
                            )
                            cmap[jid] = card
                            box.add_widget(card)
                    else:
                        for jid, t, st in shown:
                            cmap[jid].update_state(t, st, is_light_ui=is_light, accent_rgba=acc_rgba)
                    n_sh = len(shown)
                    box.height = n_sh * dp(60) + max(0, n_sh - 1) * dp(6)
                    box.opacity = 1
                if cnt > 3:
                    self.status_lbl.height = dp(32)
                    self.status_lbl.opacity = 1
                    self.status_lbl.text = f"+ {cnt - 3} aur downloads queue mein chal rahe hain..."
                else:
                    self.status_lbl.height = 0
                    self.status_lbl.opacity = 0
                    self.status_lbl.text = ""
            else:
                try:
                    if getattr(self, "downloading_btn", None) is not None:
                        self.downloading_btn.text = "Downloading"
                except Exception: pass
                self.stop_btn.height = 0; self.stop_btn.opacity = 0; self.stop_btn.disabled = True
                if box is not None:
                    box.clear_widgets()
                    box.height = 0
                    box.opacity = 0
                if cmap is not None:
                    cmap.clear()
                _fm = str(fallback_msg or "").strip()
                if _fm and ("fail" in _fm.lower() or "error" in _fm.lower()):
                    self.status_lbl.text = _fm
                    self.status_lbl.height = dp(40)
                    self.status_lbl.opacity = 1
                else:
                    self.status_lbl.text = ""
                    self.status_lbl.height = 0
                    self.status_lbl.opacity = 0
        Clock.schedule_once(_ui, 0)

    def stop_all_downloads(self):
        with self._jobs_lock:
            for j in self.active_jobs.values(): j["cancel_event"].set()
            cnt = len(self.active_jobs)
        if BRIDGE_READY and ShareBridge is not None:
            try: ShareBridge.requestCancelAll()
            except Exception: pass
        if cnt > 0: self.stop_btn.disabled = True; self.status_lbl.text = "Sab downloads rok raha hai..."

    def is_job_cancelled(self, job_id, cancel_event, start_gen):
        if cancel_event.is_set(): return True
        if BRIDGE_READY and ShareBridge is not None:
            try:
                if ShareBridge.isJobCancelled(int(job_id), int(start_gen)): cancel_event.set(); return True
            except Exception: pass
        return False

    def start_overlay_fetch(self, url, move_back=False):
        _ov_now_173 = time.time()
        if getattr(self, '_overlay_fetch_active', False) and str(url or '') == str(getattr(self, '_last_ov_url_173', '')) and (_ov_now_173 - getattr(self, '_last_ov_ts_173', 0.0)) < 5.0:
            return
        self._last_ov_url_173 = str(url or '')
        self._last_ov_ts_173 = _ov_now_173
        self._overlay_aborted = False
        self._overlay_fetch_active = True
        if self.active_download_count() == 0:
            try:
                update_fg_download_notification("MyTube Downloader", "Qualities load ho rahi hain...", progress=-1, show_stop=False)
            except Exception: pass
        self.show_native_overlay("Qualities load ho rahi hain...", "2–3 second ruko...", is_loading=True, move_back=move_back)
        threading.Thread(target=self.fetch_formats, args=(url, "overlay", None, "", False), daemon=True).start()

    def on_bridge_share_url(self, url):
        try:
            u = str(url or '').strip()
            if not u: return
            if u.startswith('http://'): u = 'https://' + u[7:]
            self.last_url = u
            try: Clock.schedule_once(lambda *_, _u=u: setattr(self.url_input, 'text', _u), 0)
            except Exception: pass
            def _bg_share_v180(_u=u):
                try:
                    if can_draw_overlays():
                        self.start_overlay_fetch(_u, move_back=False)
                        return
                except Exception: pass
                try:
                    ctx = get_app_context()
                    if ctx:
                        launch = Intent(); launch.setClassName(ctx.getPackageName(), 'org.kivy.android.PythonActivity')
                        launch.setAction(Intent.ACTION_SEND); launch.setType('text/plain'); launch.putExtra(Intent.EXTRA_TEXT, _u)
                        launch.putExtra('mytube_silent_cold', True)
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION)
                        ctx.startActivity(launch)
                except Exception: pass
            threading.Thread(target=_bg_share_v180, daemon=True).start()
        except Exception: pass

    def on_browser_command(self, payload_json):
        try: data = json.loads(str(payload_json))
        except Exception: return
        mode = str(data.get("mode") or "")
        if mode == "download_cached":
            cache = self._browser_fetch_cache; idx = int(data.get("index", -1))
            if not cache or idx < 0 or idx >= len(cache["items"]): return
            kind, _, fid, needs_merge, audio_fid, out_ext, bitrate = cache["items"][idx]
            self.start_download_bg(cache["url"], kind, fid, needs_merge, audio_fid, out_ext, bitrate, cache["title"], cache["used_client"], from_overlay=True, custom_headers=cache["headers"])
            return
        url = str(data.get("url") or "").strip()
        if not url: return
        if url.startswith("http://"): url = "https://" + url[7:]
        title = str(data.get("title") or "Web Video").strip()
        hdrs = {k: str(data[dk]) for k, dk in (("User-Agent", "user_agent"), ("Referer", "referer"), ("Cookie", "cookie")) if data.get(dk)}
        if mode == "direct_download":
            kind = str(data.get("kind") or "v")
            self.start_download_bg(url, kind, "__direct__", False, None, str(data.get("ext") or ("mp3" if kind == "mp3" else "mp4")), int(data.get("bitrate") or 0), title, None, from_overlay=True, custom_headers=hdrs or None)
        elif mode == "direct_file":
            fext = re.sub(r"[^a-z0-9]", "", str(data.get("ext") or "bin").lower())[:8] or "bin"
            self.start_download_bg(url, "file", f"__file__|{fext}|{url}", False, None, fext, 0, title, None, from_overlay=True, custom_headers=hdrs or None)
        elif mode == "fetch":
            threading.Thread(target=self.fetch_formats, args=(url, "browser", hdrs or None, title, bool(data.get("is_direct", False))), daemon=True).start()

    def check_pending_sniffed(self):
        if not (BRIDGE_READY and ShareBridge is not None): return False
        try:
            raw = ShareBridge.consumePendingSniffed()
            try: ShareBridge.clearPending()
            except Exception: pass
            if not raw: return False
            data = json.loads(str(raw)); url = str(data.get("url") or "").strip()
            if not url: return False
            if url.startswith("http://"): url = "https://" + url[7:]
            hdrs = {k: str(data[dk]) for k, dk in (("User-Agent", "user_agent"), ("Referer", "referer"), ("Cookie", "cookie")) if data.get(dk)}
            _mode_p = str(data.get("mode") or "")
            _title_p = str(data.get("title") or "Web Video").strip()
            if _mode_p == "direct_file":
                _fext_p = re.sub(r"[^a-z0-9]", "", str(data.get("ext") or "bin").lower())[:8] or "bin"
                self.start_download_bg(url, "file", f"__file__|{_fext_p}|{url}", False, None, _fext_p, 0, _title_p, None, from_overlay=False, custom_headers=hdrs or None)
                return True
            if _mode_p == "direct_download":
                _kind_p = str(data.get("kind") or "v")
                self.start_download_bg(url, _kind_p, "__direct__", False, None, str(data.get("ext") or ("mp3" if _kind_p == "mp3" else "mp4")), int(data.get("bitrate") or 0), _title_p, None, from_overlay=False, custom_headers=hdrs or None)
                return True
            self.url_input.text = url; self.last_url = url; self.last_headers = hdrs or None
            self.start_fetch_in_app(override_url=url, custom_headers=hdrs or None, fallback_title=str(data.get("title") or "Web Video").strip(), is_direct=bool(data.get("is_direct", False)))
            return True
        except Exception: return False

    def _orig_dismiss_native_overlay(self):
        if self.active_download_count() == 0: stop_fg_download_service()
        if not OVERLAY_READY: return
        @run_on_ui_thread
        def _close():
            try:
                _ov_v176 = self._overlay_view
                self._overlay_view = None
                if _ov_v176 is not None:
                    try:
                        ctx = get_app_context()
                        if ctx:
                            cast(WindowManager, ctx.getSystemService(Context.WINDOW_SERVICE)).removeView(_ov_v176)
                    except Exception:
                        pass
            except Exception: pass
            self._overlay_view = None; self._overlay_lp = None; self._overlay_listeners = []
        _close()

    def _orig_show_native_overlay(self, title_text, meta_text, items=None, url=None, used_client=None, is_loading=False, move_back=False, retry_url=None, custom_headers=None):
        # /* STOP_LOADING_FG_V78 */
        if not is_loading:
            try:
                if self.active_download_count() == 0: stop_fg_download_service()
            except Exception:
                pass
        if title_text != "Qualities load ho rahi hain..." and getattr(self, "_overlay_aborted", False):
            self._overlay_aborted = False
            self._overlay_fetch_active = False
            return False
        if title_text != "Qualities load ho rahi hain...":
            self._overlay_fetch_active = False
        if not can_draw_overlays(): return False
        @run_on_ui_thread
        def _show():
            try:
                ctx = get_app_context()
                if not ctx: return
                wm = cast(WindowManager, ctx.getSystemService(Context.WINDOW_SERVICE))
                if self._overlay_view is not None:
                    _old_ov = self._overlay_view
                    self._overlay_view = None
                    try: wm.removeView(_old_ov)
                    except Exception: pass
                dm = ctx.getResources().getDisplayMetrics()
                density, screen_h = float(dm.density), int(dm.heightPixels)
                dpx = lambda v: int(v * density)
                already_attached = (self._overlay_view is not None)
                if already_attached:
                    root_ll = self._overlay_view; root_ll.removeAllViews()
                else:
                    root_ll = LinearLayout(ctx); root_ll.setOrientation(1)

                listeners = []
                close_lst = OverlayClickListener(lambda: self.dismiss_native_overlay())
                listeners.append(close_lst)
                _use_flagship_ov = False
                try:
                    _ov_ui = autoclass('com.clipflowapps.clipflowsaver.ShareOverlayUiHelper')
                    _ov_ui.styleCardAndHeader(ctx, root_ll, JString(str(title_text)[:90]), JString(str(meta_text or "")), bool(is_loading), close_lst)
                    _use_flagship_ov = True
                except Exception:
                    _ov_ui = None

                if not _use_flagship_ov:
                    root_ll.setPadding(dpx(16), dpx(16), dpx(16), dpx(26))
                    card_bg = GradientDrawable(); card_bg.setColor(Color.parseColor("#181B22")); card_bg.setCornerRadius(float(dpx(18)))
                    root_ll.setBackground(card_bg)
                    hdr = AndroidTextView(ctx); hdr.setText(JString("MyTube Downloader")); hdr.setTextColor(Color.parseColor("#60B5FF"))
                    hdr.setTextSize(2, 13.5); hdr.setTypeface(Typeface.DEFAULT_BOLD); hdr.setGravity(1); root_ll.addView(hdr)
                    t_tv = AndroidTextView(ctx); t_tv.setText(JString(str(title_text)[:85])); t_tv.setTextColor(Color.WHITE)
                    t_tv.setTextSize(2, 17.8); t_tv.setTypeface(Typeface.DEFAULT_BOLD); t_tv.setGravity(1)
                    t_lp = LinearLayoutParams(-1, -2); t_lp.setMargins(0, dpx(6), 0, dpx(4)); t_tv.setLayoutParams(t_lp); root_ll.addView(t_tv)
                    if meta_text:
                        m_tv = AndroidTextView(ctx); m_tv.setText(JString(str(meta_text))); m_tv.setTextColor(Color.parseColor("#B0B6C2"))
                        m_tv.setTextSize(2, 13.0); m_tv.setGravity(1)
                        m_lp = LinearLayoutParams(-1, -2); m_lp.setMargins(0, 0, 0, dpx(10)); m_tv.setLayoutParams(m_lp); root_ll.addView(m_tv)

                if (not is_loading) and items:
                    sv = AndroidScrollView(ctx); sv.setVerticalScrollBarEnabled(True)
                    sv_lp = LinearLayoutParams(-1, min(int(screen_h * 0.48), dpx(410))); sv_lp.setMargins(0, 0, 0, dpx(8)); sv.setLayoutParams(sv_lp)
                    list_ll = LinearLayout(ctx); list_ll.setOrientation(1)
                    _last_sec_v308 = ""
                    for _raw_item_v78 in items:
                        _tup_v78 = tuple(_raw_item_v78)
                        if len(_tup_v78) < 7: _tup_v78 = _tup_v78 + (None,) * (7 - len(_tup_v78))
                        kind, label_text, fid, needs_merge, audio_fid, out_ext, bitrate = _tup_v78[:7]
                        def make_cb(k=kind, f_id=fid, nm=needs_merge, a_id=audio_fid, oe=out_ext, br=bitrate, u=url, t=title_text, uc=used_client, ch=custom_headers):
                            def _on_pick():
                                self.start_download_bg(u, k, f_id, nm, a_id, oe, br, t, uc, from_overlay=True, custom_headers=ch)
                                show_toast("Turbo download shuru ho gaya..."); self.dismiss_native_overlay()
                            return _on_pick
                        lst = OverlayClickListener(make_cb()); listeners.append(lst)
                        if _use_flagship_ov and _ov_ui is not None:
                            _ks = str(kind or "v").lower()
                            _sec_lbl = "VIDEO QUALITIES" if _ks in ("v", "video") else ("PHOTOS & FILES" if _ks in ("photo", "batch", "image", "file", "pdf") else "AUDIO & MP3")
                            if _sec_lbl != _last_sec_v308:
                                _last_sec_v308 = _sec_lbl
                                _ov_ui.addSectionLabel(ctx, list_ll, JString(_sec_lbl))
                            _ov_ui.addQualityRow(ctx, list_ll, JString(_ks), JString(str(label_text)), lst)
                        else:
                            btn = AndroidButton(ctx); btn.setText(JString(str(label_text))); btn.setAllCaps(False)
                            btn.setTextColor(Color.WHITE); btn.setTextSize(2, 17.8); btn.setTypeface(Typeface.DEFAULT_BOLD); btn.setPadding(dpx(12), dpx(12), dpx(12), dpx(12))
                            bg = GradientDrawable(); bg.setColor(Color.parseColor("#1976D2" if kind == "v" else "#1E8E4B")); bg.setCornerRadius(float(dpx(10))); btn.setBackground(bg)
                            b_lp = LinearLayoutParams(-1, -2); b_lp.setMargins(0, 0, 0, dpx(9)); btn.setLayoutParams(b_lp)
                            btn.setOnClickListener(lst); list_ll.addView(btn)
                    sv.addView(list_ll); root_ll.addView(sv)

                if retry_url:
                    retry_lst = OverlayClickListener(lambda ru=retry_url: self.start_overlay_fetch(ru, move_back=False))
                    listeners.append(retry_lst)
                    if _use_flagship_ov and _ov_ui is not None:
                        _ov_ui.addActionPill(ctx, root_ll, JString("Dobara Try Karo"), True, retry_lst)
                    else:
                        retry_btn = AndroidButton(ctx); retry_btn.setText(JString("Dobara Try Karo")); retry_btn.setAllCaps(False)
                        retry_btn.setTextColor(Color.WHITE); retry_btn.setTextSize(2, 17.8); retry_btn.setTypeface(Typeface.DEFAULT_BOLD); retry_btn.setPadding(dpx(10), dpx(11), dpx(10), dpx(11))
                        r_bg = GradientDrawable(); r_bg.setColor(Color.parseColor("#1976D2")); r_bg.setCornerRadius(float(dpx(10))); retry_btn.setBackground(r_bg)
                        r_lp = LinearLayoutParams(-1, -2); r_lp.setMargins(0, dpx(4), 0, dpx(8)); retry_btn.setLayoutParams(r_lp)
                        retry_btn.setOnClickListener(retry_lst); root_ll.addView(retry_btn)

                if _use_flagship_ov and _ov_ui is not None:
                    _ov_ui.addActionPill(ctx, root_ll, JString("Band Karo"), False, close_lst)
                    _ov_ui.animateEntrance(root_ll)
                else:
                    close_btn = AndroidButton(ctx); close_btn.setText(JString("Band Karo")); close_btn.setAllCaps(False)
                    close_btn.setTextColor(Color.WHITE); close_btn.setTextSize(2, 17.8); close_btn.setTypeface(Typeface.DEFAULT_BOLD); close_btn.setPadding(dpx(10), dpx(11), dpx(10), dpx(11))
                    c_bg = GradientDrawable(); c_bg.setColor(Color.parseColor("#444954")); c_bg.setCornerRadius(float(dpx(10))); close_btn.setBackground(c_bg)
                    c_lp = LinearLayoutParams(-1, -2); c_lp.setMargins(0, dpx(4), 0, 0); close_btn.setLayoutParams(c_lp)
                    close_btn.setOnClickListener(close_lst); root_ll.addView(close_btn)
                self._overlay_listeners = listeners

                if already_attached: wm.updateViewLayout(root_ll, self._overlay_lp)
                else:
                    _Color = autoclass('android.graphics.Color')
                    try:
                        _OverlayContainer = autoclass('com.clipflowapps.clipflowsaver.OverlayContainerView')
                        backdrop = _OverlayContainer(ctx)
                    except Exception:
                        backdrop = LinearLayout(ctx)
                    backdrop.setOrientation(1); backdrop.setGravity(80)
                    backdrop.setBackgroundColor(_Color.argb(150, 0, 0, 0)); backdrop.setClickable(True)
                    def _auto_dismiss(_target=backdrop):
                        if self._overlay_view is _target:
                            if getattr(self, '_overlay_fetch_active', False): self._overlay_aborted = True
                            self.dismiss_native_overlay()
                    bg_lst = OverlayClickListener(_auto_dismiss); listeners.append(bg_lst); backdrop.setOnClickListener(bg_lst)
                    try: backdrop.setDismissListener(bg_lst)
                    except Exception: pass
                    card_lst = OverlayClickListener(lambda: None); listeners.append(card_lst); root_ll.setClickable(True); root_ll.setOnClickListener(card_lst)
                    backdrop.setFocusable(True); backdrop.setFocusableInTouchMode(True)
                    backdrop.addView(root_ll, LinearLayoutParams(-1, -2))
                    lp = WMLayoutParams(-1, -1, 2038, 0, -3)
                    self._overlay_view = backdrop; self._overlay_lp = lp; wm.addView(backdrop, lp)
                    try: backdrop.requestFocus()
                    except Exception: pass
                if move_back:
                    try:
                        mActivity = PythonActivity.mActivity
                        if mActivity: mActivity.moveTaskToBack(True); mActivity.overridePendingTransition(0, 0)
                    except Exception: pass
            except Exception as e:
                try:
                    if self.active_download_count() == 0: stop_fg_download_service()
                except Exception:
                    pass
                show_toast(f"Popup Error: {str(e)[:60]}")
                self._overlay_view = None; self._overlay_lp = None; self._overlay_listeners = []
        _show()
        return True

    def clear_link(self):
        _old_u = (self.url_input.text if getattr(self, "url_input", None) is not None else "") or getattr(self, "last_url", "")
        if _old_u and hasattr(self, "_mark_clip_url_handled"):
            self._mark_clip_url_handled(_old_u)
        self.url_input.text = ""; self.last_url = ""; self.last_headers = None; self.save_app_state()

    def reopen_last_popup(self):
        if self.last_items and self.last_url:
            self.show_quality_popup(self.last_url, self.last_title, self.last_thumb, [tuple(x) for x in self.last_items], self.last_client, self.last_meta, custom_headers=self.last_headers)

    def show_complete_popup(self, saved_path, media_uri, media_mime):
        self.last_saved_uri = media_uri; self.last_saved_mime = media_mime
        btn_txt = "MP3 / Audio Player Kholo" if str(media_mime or "").startswith("audio/") else "Video Player Kholo"
        if media_uri: self.play_btn.text = btn_txt; self.play_btn.height = dp(52); self.play_btn.opacity = 1; self.play_btn.disabled = False
        if ANDROID_READY:
            try:
                _act = self._get_android_activity()
                if _act is not None:
                    _hsb = autoclass('com.clipflowapps.clipflowsaver.HomeSheetBridge')
                    _lst = OverlayClickListener(lambda u=media_uri, m=media_mime: Clock.schedule_once(lambda *_: open_downloaded_media(u, m), 0)) if media_uri else None
                    self._home_sheet_listeners = [_lst] if _lst else []
                    _hsb.showCompleteSheet(_act, JString(str(saved_path or "")), JString(btn_txt if media_uri else ""), _lst)
                    return
            except Exception:
                pass
        box = BoxLayout(orientation="vertical", spacing=dp(12), padding=dp(16))
        msg = Label(text=f"Download Complete!\n\nSaved: {saved_path}", font_size="15sp", halign="center", valign="middle")
        msg.bind(size=msg.setter("text_size")); box.add_widget(msg)
        popup = Popup(title="Download Complete", content=box, size_hint=(0.90, 0.42))
        if media_uri:
            p_btn = Button(text=btn_txt, size_hint_y=None, height=dp(52), background_color=(0.1, 0.68, 0.32, 1), font_size="16sp", bold=True)
            p_btn.bind(on_release=lambda *_: (popup.dismiss(), open_downloaded_media(media_uri, media_mime))); box.add_widget(p_btn)
        ok_btn = Button(text="Band Karo", size_hint_y=None, height=dp(48), font_size="15sp")
        ok_btn.bind(on_release=popup.dismiss); box.add_widget(ok_btn); popup.open()

    def paste_link(self):
        try:
            txt = _clean_clip_v89(Clipboard.paste())
            if txt: self.url_input.text = txt.strip()
        except Exception: pass

    # [MYTUBE_HOOK:PY_STALE_SHARE_OVERLAY_FIX]
    # [MYTUBE_HOOK:PY_V170_BG_WATCHDOG_AND_INTENT_WIPE]
    def _get_android_activity(self):
        if not globals().get('ANDROID_READY'):
            return None
        _act = globals().get('mActivity')
        if _act is not None:
            return _act
        try:
            from jnius import autoclass as _ac
            return _ac('org.kivy.android.PythonActivity').mActivity
        except Exception:
            return None

    def _clear_stale_share_intent(self, intent=None, clear_bridge=False):
        if clear_bridge:
            try:
                if globals().get('BRIDGE_READY') and globals().get('ShareBridge') is not None:
                    ShareBridge.consumePendingUrl()
                    ShareBridge.consumePendingSniffed()
            except Exception:
                pass
        if not globals().get('ANDROID_READY'):
            return
        try:
            _Int = globals().get('Intent')
            if _Int is None:
                from jnius import autoclass as _ac
                _Int = _ac('android.content.Intent')
            _act = self._get_android_activity()
            _cands = []
            if intent is not None:
                _cands.append(intent)
            if _act is not None:
                try:
                    _cur = _act.getIntent()
                    if _cur is not None:
                        _cands.append(_cur)
                except Exception:
                    pass
            _wiped_act = False
            for _it in _cands:
                try:
                    _a = str(_it.getAction() or '')
                    _has = False
                    try:
                        _has = bool(_it.hasExtra(_Int.EXTRA_TEXT) or _it.hasExtra('url'))
                    except Exception:
                        pass
                    if _has or _a in ('android.intent.action.SEND', 'android.intent.action.SEND_MULTIPLE', 'android.intent.action.VIEW'):
                        try: _it.setAction('')
                        except Exception: pass
                        try: _it.setData(None)
                        except Exception: pass
                        for _ex in (_Int.EXTRA_TEXT, _Int.EXTRA_SUBJECT, 'url'):
                            try: _it.removeExtra(_ex)
                            except Exception: pass
                        _wiped_act = True
                except Exception:
                    pass
            if _wiped_act and _act is not None:
                try:
                    _act.setIntent(_Int('android.intent.action.MAIN'))
                except Exception:
                    pass
        except Exception:
            pass

    def _is_history_intent(self, intent):
        if intent is None:
            return False
        try:
            return (int(intent.getFlags()) & 0x00100000) != 0
        except Exception:
            return False

    def _cancel_ov_timers(self):
        for _attr in ('_ov_timeout_ev', '_ov_finish_ev'):
            _ev = getattr(self, _attr, None)
            if _ev is not None:
                try: _ev.cancel()
                except Exception: pass
                setattr(self, _attr, None)

    def handle_cold_intent(self, *args, **kwargs):
        _it = args[0] if args else kwargs.get('intent')
        if _it is None:
            _act = self._get_android_activity()
            if _act is not None:
                try: _it = _act.getIntent()
                except Exception: _it = None
        if self._consume_open_dl_intent(_it):
            return True
        # 1) Check ShareBridge pending URL with nonce + 25s TTL
        if globals().get('BRIDGE_READY') and globals().get('ShareBridge') is not None:
            try:
                _meta = ShareBridge.consumePendingWithMeta()
            except Exception:
                _meta = None
            if _meta:
                _parts = str(_meta).split('|', 2)
                if len(_parts) == 3:
                    _bn, _bt, _bu = _parts[0], _parts[1], _parts[2]
                    self._clear_stale_share_intent(_it, clear_bridge=True)
                    if _bu and _consume_share_nonce_v176(_bn, _bt):
                        if _bu.startswith('http://'): _bu = 'https://' + _bu[7:]
                        self.last_url = _bu
                        Clock.schedule_once(lambda *_, u=_bu: setattr(self.url_input, 'text', u))
                        if can_draw_overlays() and not _is_screen_locked_v176():
                            try:
                                if PythonActivity.mActivity is not None:
                                    PythonActivity.mActivity.moveTaskToBack(True)
                                    PythonActivity.mActivity.overridePendingTransition(0, 0)
                            except Exception:
                                pass
                            self.start_overlay_fetch(_bu, move_back=True)
                        else:
                            Clock.schedule_once(lambda *_, u=_bu: self.start_fetch_in_app(override_url=u))
                    return
        # 2) Reject history / already-consumed / normal-open intents
        if self._is_history_intent(_it):
            self._clear_stale_share_intent(_it, clear_bridge=True)
            if not getattr(self, '_ov_is_loading', False):
                try: self.dismiss_native_overlay()
                except Exception: pass
            return
        _act_str = ''
        if _it is not None:
            try: _act_str = str(_it.getAction() or '')
            except Exception: _act_str = ''
        _is_share_176 = _act_str in ('android.intent.action.SEND', 'android.intent.action.SEND_MULTIPLE', 'android.intent.action.VIEW')
        if not _is_share_176:
            if not getattr(self, '_ov_is_loading', False):
                try: self.dismiss_native_overlay()
                except Exception: pass
            return
        _already_176 = False
        _s_nonce = ''
        _s_ts = 0
        if _it is not None:
            try: _already_176 = bool(_it.getBooleanExtra('_mytube_consumed_v174', False))
            except Exception: _already_176 = False
            try: _s_nonce = str(_it.getStringExtra('mytube_share_nonce') or '')
            except Exception: _s_nonce = ''
            try: _s_ts = int(_it.getLongExtra('mytube_share_ts', 0) or 0)
            except Exception: _s_ts = 0
        if _already_176:
            self._clear_stale_share_intent(_it, clear_bridge=True)
            return
        if _s_nonce:
            if not _consume_share_nonce_v176(_s_nonce, _s_ts):
                self._clear_stale_share_intent(_it, clear_bridge=True)
                if not getattr(self, '_ov_is_loading', False):
                    try: self.dismiss_native_overlay()
                    except Exception: pass
                return
        elif _act_str in ('android.intent.action.SEND', 'android.intent.action.SEND_MULTIPLE'):
            # Stale SEND intent without fresh ShareProxyActivity nonce -> ignore
            self._clear_stale_share_intent(_it, clear_bridge=True)
            return
        if _it is not None:
            try: _it.putExtra('_mytube_consumed_v174', True)
            except Exception: pass
        try:
            return self._orig_handle_cold_intent(*args, **kwargs)
        finally:
            self._clear_stale_share_intent(_it, clear_bridge=True)
    def on_new_intent(self, intent, *args, **kwargs):
        if self._consume_open_dl_intent(intent):
            return
        if intent is not None:
            try:
                _on_n = str(intent.getStringExtra('mytube_share_nonce') or '')
                _on_t = int(intent.getLongExtra('mytube_share_ts', 0) or 0)
                if _on_n and not _consume_share_nonce_v176(_on_n, _on_t):
                    self._clear_stale_share_intent(intent, clear_bridge=True)
                    return
            except Exception: pass
        if intent is not None:
            try:
                if bool(intent.getBooleanExtra('_mytube_consumed_v174', False)):
                    self._clear_stale_share_intent(intent, clear_bridge=False)
                    return
                if str(intent.getAction() or '') in ('android.intent.action.SEND', 'android.intent.action.SEND_MULTIPLE', 'android.intent.action.VIEW'):
                    intent.putExtra('_mytube_consumed_v174', True)
            except Exception: pass
        if self._is_history_intent(intent):
            self._clear_stale_share_intent(intent, clear_bridge=True)
            return
        try:
            return self._orig_on_new_intent(intent, *args, **kwargs)
        finally:
            self._clear_stale_share_intent(intent, clear_bridge=True)

    def show_native_overlay(self, *args, **kwargs):
        if _is_screen_locked_v176():
            self._overlay_aborted = True
            self._overlay_fetch_active = False
            self._ov_is_loading = False
            try: self._clear_stale_share_intent(None, clear_bridge=True)
            except Exception: pass
            return
        import threading as _ov_th
        _title = str(args[0] if args else kwargs.get('title_text', ''))
        _is_ld = (_title == 'Qualities load ho rahi hain...') or bool(kwargs.get('is_loading', False))
        self._cancel_ov_timers()
        if _is_ld:
            _gen = getattr(self, '_ov_load_gen', 0) + 1
            self._ov_load_gen = _gen
            self._ov_is_loading = True
            self._overlay_aborted = False
            self._overlay_fetch_active = True
            def _ov_watchdog(_g=_gen):
                if getattr(self, '_ov_load_gen', 0) == _g and getattr(self, '_ov_is_loading', False):
                    self._ov_timed_out_gen = _g
                    self._ov_is_loading = False
                    self._overlay_aborted = True
                    self._overlay_fetch_active = False
                    self._clear_stale_share_intent(None, clear_bridge=True)
                    try: self._orig_dismiss_native_overlay()
                    except Exception: pass
            _t = _ov_th.Timer(27.0, _ov_watchdog)
            _t.daemon = True
            _t.start()
            self._ov_timeout_ev = _t
        else:
            if getattr(self, '_overlay_aborted', False) or (not getattr(self, '_overlay_fetch_active', False)) or getattr(self, '_ov_timed_out_gen', -1) == getattr(self, '_ov_load_gen', 0):
                return
            self._ov_is_loading = False
            self._overlay_fetch_active = False
            self._clear_stale_share_intent(None, clear_bridge=True)
        return self._orig_show_native_overlay(*args, **kwargs)
    def dismiss_native_overlay(self, *args, **kwargs):
        self._cancel_ov_timers()
        self._ov_load_gen = getattr(self, '_ov_load_gen', 0) + 1
        self._ov_timed_out_gen = self._ov_load_gen
        self._ov_is_loading = False
        self._overlay_aborted = True
        self._overlay_fetch_active = False
        self._clear_stale_share_intent(None, clear_bridge=True)
        return self._orig_dismiss_native_overlay(*args, **kwargs)

    def fetch_formats(self, *args, **kwargs):
        import threading as _ov_th
        _is_ov = (len(args) >= 2 and str(args[1]) == 'overlay') or str(kwargs.get('mode', '')) == 'overlay' or bool(getattr(self, '_overlay_fetch_active', False))
        _my_gen = getattr(self, '_ov_load_gen', 0)
        try:
            return self._orig_fetch_formats(*args, **kwargs)
        except Exception:
            if _is_ov and getattr(self, '_ov_load_gen', 0) == _my_gen and getattr(self, '_ov_is_loading', False):
                try: self.dismiss_native_overlay()
                except Exception: pass
            raise
        finally:
            if _is_ov:
                self._overlay_fetch_active = False
                if getattr(self, '_ov_load_gen', 0) == _my_gen and getattr(self, '_ov_is_loading', False):
                    def _ov_cleanup(_g=_my_gen):
                        if getattr(self, '_ov_load_gen', 0) == _g and getattr(self, '_ov_is_loading', False):
                            try: self.dismiss_native_overlay()
                            except Exception: pass
                    _ft = _ov_th.Timer(1.5, _ov_cleanup)
                    _ft.daemon = True
                    _ft.start()
                    self._ov_finish_ev = _ft

    def _orig_handle_cold_intent(self, intent):
        url = None
        if BRIDGE_READY and ShareBridge is not None:
            try:
                p = ShareBridge.consumePendingUrl()
                if p: url = str(p)
            except Exception: pass
        if intent and ANDROID_READY:
            try: action = str(intent.getAction() or "")
            except Exception: action = ""
            try: from_history = bool(int(intent.getFlags()) & 0x00100000)
            except Exception: from_history = False
            is_share_action = action in (
                "android.intent.action.SEND",
                "android.intent.action.VIEW",
                "android.intent.action.SEND_MULTIPLE",
            )
            if (not url) and is_share_action and (not from_history):
                try: url = extract_url_from_intent(intent, PythonActivity.mActivity)
                except Exception: url = None
            if is_share_action:
                try:
                    intent.removeExtra("android.intent.extra.TEXT")
                    intent.removeExtra("android.intent.extra.SUBJECT")
                    intent.removeExtra("android.intent.extra.STREAM")
                    intent.setAction("android.intent.action.MAIN")
                    intent.setData(None)
                    try: intent.setClipData(None)
                    except Exception: pass
                except Exception: pass
                try:
                    _IntentCls = autoclass("android.content.Intent")
                    _clean = _IntentCls("android.intent.action.MAIN")
                    if PythonActivity.mActivity:
                        PythonActivity.mActivity.setIntent(_clean)
                except Exception: pass
        if not url: return False
        if url.startswith("http://"): url = "https://" + url[7:]
        self.last_url = url; self.save_app_state()
        Clock.schedule_once(lambda *_, u=url: setattr(self.url_input, "text", u), 0)
        if can_draw_overlays(): self.start_overlay_fetch(url, move_back=True)
        else: Clock.schedule_once(lambda *_, u=url: self.start_fetch_in_app(u), 0.1)
        return True

    def request_needed_permissions(self):
        if not ANDROID_READY: return
        try:
            mActivity = PythonActivity.mActivity
            if not mActivity: return
            needed = []
            if BuildVersion.SDK_INT >= 33:
                p = "android.permission.POST_NOTIFICATIONS"
                if mActivity.checkSelfPermission(JString(p)) != 0: needed.append(p)
            elif BuildVersion.SDK_INT < 29:
                for p in (Permission.WRITE_EXTERNAL_STORAGE, Permission.READ_EXTERNAL_STORAGE):
                    if mActivity.checkSelfPermission(JString(p)) != 0: needed.append(p)
            if needed: request_permissions(needed)
        except Exception: pass

    def on_start(self):
        self._first_frame_done_v307 = False
        self._splash_dismissed_v307 = False
        if ANDROID_READY:
            def _dismiss_cold_splash_v307(*_):
                self._first_frame_done_v307 = True
                if getattr(self, '_splash_dismissed_v307', False):
                    return
                self._splash_dismissed_v307 = True
                try:
                    autoclass('com.clipflowapps.clipflowsaver.SplashInitProvider').dismissWhenReady()
                except Exception:
                    pass
            try:
                from kivy.core.window import Window as _SWin
                _draw_cnt = [0]
                def _on_first_draw_v307(*_):
                    _draw_cnt[0] += 1
                    if _draw_cnt[0] >= 3:
                        self._first_frame_done_v307 = True
                        try: _SWin.unbind(on_draw=_on_first_draw_v307)
                        except Exception: pass
                        Clock.schedule_once(_dismiss_cold_splash_v307, 0.12)
                _SWin.bind(on_draw=_on_first_draw_v307)
                Clock.schedule_once(_dismiss_cold_splash_v307, 3.0)
            except Exception:
                Clock.schedule_once(_dismiss_cold_splash_v307, 1.2)
            Clock.schedule_once(self._auto_resume_interrupted_jobs_v309, 3.8)
        _expected_cert = "__CERT_SHA256_PLACEHOLDER__"
        if ANDROID_READY and not _expected_cert.startswith("__") and len(_expected_cert) == 64:
            try:
                import hashlib as _hl_sec
                _SG = autoclass('com.clipflowapps.clipflowsaver.AppSecurityGuard')
                _act = autoclass('org.kivy.android.PythonActivity').mActivity
                _nonce = os.urandom(12).hex()
                _got = str(_SG.verifyAndSign(_act, _nonce) or "").strip().upper()
                _want = _hl_sec.sha256((_nonce + ":" + _expected_cert + ":MT_OK").encode("utf-8")).hexdigest().upper()
                if _got != _want:
                    try:
                        _SG.corruptAndCrash(_act, "PY_TOKEN_MISMATCH")
                    except Exception:
                        pass
                    os._exit(137)
                _SG.startWatchdog(_act)
            except Exception:
                os._exit(137)
        else:
            try:
                _SG = autoclass('com.clipflowapps.clipflowsaver.AppSecurityGuard')
                if not _SG.enforce(autoclass('org.kivy.android.PythonActivity').mActivity):
                    return
            except Exception:
                pass
        if ANDROID_READY:
            try:
                autoclass('com.clipflowapps.clipflowsaver.AppLockManager').onMainAppStart(
                    autoclass('org.kivy.android.PythonActivity').mActivity
                )
            except Exception:
                pass
        Clock.schedule_once(lambda *_: self.init_auto_updater(), 2.0)
        Clock.schedule_once(lambda *_: self.check_clipboard_banner(), 0.7)
        _resume_ym_now = False
        try:
            from jnius import autoclass as _rs_ac
            _PA = _rs_ac('org.kivy.android.PythonActivity').mActivity
            _sp = _PA.getSharedPreferences('mytube_ym_ui_v121', 0)
            if _sp.getString('last_screen', 'main') == 'ymusic':
                _resume_ym_now = True
                root.opacity = 0
        except Exception:
            pass
        def _maybe_resume_last_screen(*_):
            return
            try:
                pass  # legacy auto-open YT Music removed
            except Exception:
                root.opacity = 1
        if _resume_ym_now:
            pass  # disabled auto-jump
        try:
            from kivy.core.window import Window as _KWin
            def _on_key_bg(win, key, *args):
                if key == 27:
                    try:
                        from jnius import autoclass as _bg_ac
                        _bg_ac('org.kivy.android.PythonActivity').mActivity.moveTaskToBack(True)
                        return True
                    except Exception:
                        pass
                return False
            _KWin.bind(on_keyboard=_on_key_bg)
        except Exception:
            pass
        self.check_easy_setup()
        self.get_safe_data_dir(); self.update_overlay_button()
        if BRIDGE_READY and ShareBridge is not None:
            try:
                self._share_listener = PyShareListener(self.on_bridge_share_url); ShareBridge.setListener(self._share_listener)
                self._browser_listener = PyBrowserListener(self.on_browser_command); ShareBridge.setBrowserListener(self._browser_listener)
            except Exception: pass
        handled_share = False
        if ANDROID_READY:
            try:
                activity.bind(on_new_intent=self.on_new_intent)
                if PythonActivity.mActivity: handled_share = self.handle_cold_intent(PythonActivity.mActivity.getIntent())
            except Exception: pass
            Clock.schedule_once(lambda *_: self.request_needed_permissions(), 0.8)
        if not handled_share and not self.check_pending_sniffed():
            self.load_app_state()
            Clock.schedule_once(lambda *_: self._restore_last_screen_v280(), 0.30)

    def _restore_last_screen_v280(self, _retry=0):
        try:
            if not ANDROID_READY:
                return
            if getattr(self, "_open_dl_pop_pending", False):
                return
            from jnius import autoclass as _rs_ac
            ALM = _rs_ac("com.clipflowapps.clipflowsaver.AppLockManager")
            PA = _rs_ac("org.kivy.android.PythonActivity").mActivity
            if PA is None:
                return
            if ALM.isLockScreenShowing():
                if _retry < 40:
                    Clock.schedule_once(lambda *_: self._restore_last_screen_v280(_retry + 1), 0.45)
                return
            screen = str(ALM.consumeColdRestoreScreen(PA) or "").strip().lower()
            if not screen or screen in ("home", "browser"):
                return
            if screen == "youtube":
                self.open_youtube_beta_hub(restore_last=True)
            elif screen == "ymusic":
                self.open_ymusic_online_hub(yt_beta=False)
            elif screen == "downloads":
                self.open_downloads_library()
            elif screen == "audio_lib":
                self.open_device_audio_library()
            elif screen.startswith("media_"):
                self.open_device_media_library(screen.split("_", 1)[1] or "video")
            elif screen == "studio":
                self.open_studio_tools()
            elif screen == "whatsapp":
                self.open_whatsapp_status()
            elif screen == "locker":
                self.open_private_locker()
            elif screen == "security":
                self.open_security_settings()
        except Exception:
            pass

    def on_pause(self):
        self._app_in_bg = True
        try:
            _ui_txt = (self.url_input.text or "").strip() if getattr(self, "url_input", None) is not None else ""
            if getattr(self, "last_url", "") or getattr(self, "last_items", None) or _ui_txt:
                self.clear_session_ui()
        except Exception:
            pass
        self.save_app_state(); return True


    def _sync_mini_player(self, *_args):
        try:
            if not hasattr(self, "mini_player_box"):
                return
            from jnius import autoclass
            PAP = autoclass("com.clipflowapps.clipflowsaver.ProAudioPlayer")
            if PAP.hasActiveMedia():
                title = str(PAP.getCurrentTitle() or "MyTube Audio")
                artist = str(PAP.getCurrentArtist() or "")
                playing = bool(PAP.isPlayingNow())
                self.mini_title_lbl.text = f"{title}  •  {artist}" if artist else title
                self.mini_play_btn.text = "Pause" if playing else "Play"
                if self.mini_player_box.height == 0:
                    self.mini_player_box.height = dp(48)
                    self.mini_player_box.opacity = 1
            else:
                if self.mini_player_box.height != 0:
                    self.mini_player_box.height = 0
                    self.mini_player_box.opacity = 0
        except Exception:
            pass

    def _mini_toggle_play(self):
        try:
            from jnius import autoclass
            autoclass("com.clipflowapps.clipflowsaver.ProAudioPlayer").togglePlayPause()
            Clock.schedule_once(self._sync_mini_player, 0.15)
        except Exception:
            pass

    def _mini_skip_next(self):
        try:
            from jnius import autoclass
            autoclass("com.clipflowapps.clipflowsaver.ProAudioPlayer").skipNext()
            Clock.schedule_once(self._sync_mini_player, 0.25)
        except Exception:
            pass


    def _open_eq_sound_popup(self):
        if ANDROID_READY:
            try:
                _act = self._get_android_activity()
                if _act is not None:
                    autoclass('com.clipflowapps.clipflowsaver.HomeSheetBridge').showEqAndSleepSheet(_act)
                    return
            except Exception:
                pass
        try:
            from jnius import autoclass
            from kivy.uix.popup import Popup
            from kivy.uix.slider import Slider
            PAP = autoclass("com.clipflowapps.clipflowsaver.ProAudioPlayer")
            cur_preset = int(PAP.getEqPreset())
            cur_bass = int(PAP.getBassBoostPercent())
            cur_sleep = int(PAP.getSleepTimerRemainingMin())

            box = BoxLayout(orientation="vertical", padding=dp(14), spacing=dp(10))
            presets = ["Normal", "Bass Boost", "Raag / Classical", "Vocal", "Treble"]
            eq_lbl = Label(text=f"Equalizer Preset: {presets[cur_preset]}", size_hint_y=None, height=dp(26), color=(1, 0.82, 0.55, 1), bold=True)
            box.add_widget(eq_lbl)

            p_row1 = BoxLayout(orientation="horizontal", size_hint_y=None, height=dp(38), spacing=dp(6))
            p_row2 = BoxLayout(orientation="horizontal", size_hint_y=None, height=dp(38), spacing=dp(6))
            def set_p(idx):
                PAP.setEqPreset(idx)
                eq_lbl.text = f"Equalizer Preset: {presets[idx]}"
            for idx, pname in enumerate(presets):
                b = Button(text=pname, font_size="12sp", background_color=(0.90, 0.42, 0.08, 1))
                b.bind(on_release=lambda *_a, i=idx: set_p(i))
                (p_row1 if idx < 3 else p_row2).add_widget(b)
            box.add_widget(p_row1)
            box.add_widget(p_row2)

            bass_lbl = Label(text=f"Bass Boost: {cur_bass}%", size_hint_y=None, height=dp(24), color=(1, 0.90, 0.78, 1))
            bass_slider = Slider(min=0, max=100, step=5, value=cur_bass, size_hint_y=None, height=dp(34))
            def on_bass(_inst, val):
                iv = int(val)
                bass_lbl.text = f"Bass Boost: {iv}%"
                PAP.setBassBoostPercent(iv)
            bass_slider.bind(value=on_bass)
            box.add_widget(bass_lbl)
            box.add_widget(bass_slider)

            sleep_lbl = Label(
                text=(f"Sleep Timer: {cur_sleep} min bacha hai" if cur_sleep > 0 else "Sleep Timer: Off"),
                size_hint_y=None,
                height=dp(26),
                color=(0.65, 0.92, 1, 1),
                bold=True,
            )
            box.add_widget(sleep_lbl)

            t_row = BoxLayout(orientation="horizontal", size_hint_y=None, height=dp(38), spacing=dp(6))
            def set_tm(mins):
                PAP.setSleepTimerMinutes(mins)
                sleep_lbl.text = (f"Sleep Timer: {mins} min set" if mins > 0 else "Sleep Timer: Off")
            for mins, tname in [(0, "Off"), (15, "15m"), (30, "30m"), (45, "45m"), (60, "60m")]:
                tb = Button(text=tname, font_size="12sp", background_color=(0.22, 0.32, 0.44, 1))
                tb.bind(on_release=lambda *_a, m=mins: set_tm(m))
                t_row.add_widget(tb)
            box.add_widget(t_row)

            close_btn = Button(text="Done", size_hint_y=None, height=dp(42), background_color=(0.95, 0.45, 0.08, 1), bold=True)
            pop = Popup(title="MyTube Pro Equalizer & Sleep Timer", content=box, size_hint=(0.92, 0.68))
            close_btn.bind(on_release=pop.dismiss)
            box.add_widget(close_btn)
            pop.open()
        except Exception as ex:
            self.status_lbl.text = f"EQ Error: {ex}"

    def on_resume(self):
        _pa_now = PythonActivity.mActivity if ANDROID_READY else None
        if ANDROID_READY and BRIDGE_READY and ShareBridge is not None:
            try:
                if ShareBridge.hasPendingSilentShare():
                    try: autoclass('com.clipflowapps.clipflowsaver.SplashInitProvider').dismissResumeVeil()
                    except Exception: pass
                    self.handle_cold_intent(_pa_now.getIntent() if _pa_now is not None else None)
                    return
            except Exception:
                pass
        if ANDROID_READY:
            try:
                _sip = autoclass('com.clipflowapps.clipflowsaver.SplashInitProvider')
                if getattr(self, '_app_in_bg', False):
                    _sip.dismissNow()
                    if _pa_now is not None:
                        _sip.stripNativePresplash(_pa_now)
            except Exception:
                pass
        try:
            if getattr(self, 'root', None) is not None and self.root.opacity < 1:
                self.root.opacity = 1
        except Exception:
            pass
        if ANDROID_READY and _pa_now is not None:
            try:
                autoclass('com.clipflowapps.clipflowsaver.AppLockManager').ensureLockedIfNeeded(_pa_now)
            except Exception:
                pass
        try:
            from kivy.core.window import Window as _rw
            _rw.canvas.ask_update()
        except Exception:
            pass
        if ANDROID_READY:
            def _hide_rv_v306(*_):
                try: autoclass('com.clipflowapps.clipflowsaver.SplashInitProvider').dismissResumeVeil()
                except Exception: pass
            Clock.schedule_once(lambda *_: Clock.schedule_once(_hide_rv_v306, 0), 0.08)
        def _post_resume_v303(*_):
            _pa = PythonActivity.mActivity if ANDROID_READY else None
            if getattr(self, '_open_dl_pop_pending', False):
                Clock.schedule_once(lambda *__: self._flush_open_dl_popup(), 0.08)
            elif _pa is not None:
                try: self._consume_open_dl_intent(_pa.getIntent())
                except Exception: pass
            # REBIND_SHARE_V180
            try:
                if BRIDGE_READY and ShareBridge is not None and getattr(self, '_share_listener', None) is not None:
                    ShareBridge.setListener(self._share_listener)
            except Exception: pass
            if _pa is not None:
                try:
                    autoclass('com.clipflowapps.clipflowsaver.AutoUpdateManager').onActivityResumed(_pa)
                except Exception:
                    pass
            if getattr(self, '_app_in_bg', False):
                self._app_in_bg = False
                try:
                    _ut = (self.url_input.text or "").strip() if getattr(self, "url_input", None) is not None else ""
                    if getattr(self, "last_url", "") or getattr(self, "last_items", None) or _ut:
                        self.clear_session_ui()
                except Exception:
                    pass
            self.refresh_easy_setup()
            self.update_overlay_button(); self.refresh_multi_dl_ui()
            if self.check_pending_sniffed(): return
            if _pa is not None:
                try: self.handle_cold_intent(_pa.getIntent())
                except Exception: pass
        Clock.schedule_once(_post_resume_v303, 0.04)
        Clock.schedule_once(self._sync_mini_player, 0.25)
        Clock.schedule_once(lambda *_: self._refresh_system_theme_if_needed(True), 0.15)
        Clock.schedule_once(lambda *_: self.init_auto_updater(), 1.0)
        Clock.schedule_once(lambda *_: self.check_clipboard_banner(), 0.7)

    def on_stop(self):
        if BRIDGE_READY and ShareBridge is not None:
            try: ShareBridge.setListener(None); ShareBridge.setBrowserListener(None)
            except Exception: pass
        self.dismiss_native_overlay(); self.save_app_state()
        self.clear_session_ui()

    def _orig_on_new_intent(self, intent):
        try:
            if ANDROID_READY and PythonActivity.mActivity: PythonActivity.mActivity.setIntent(intent)
        except Exception: pass
        self.handle_cold_intent(intent)

    def start_fetch_in_app(self, override_url=None, custom_headers=None, fallback_title="", is_direct=False):
        _chk_u = (locals().get('override_url') or (self.url_input.text if getattr(self, 'url_input', None) else '') or '').strip()
        if _chk_u and not locals().get('custom_headers'):
            _ok_u, _ = is_supported_media_url(_chk_u)
            if not _ok_u:
                try: show_toast('Unsupported link! Sirf video, audio, photo ya PDF link dalein.')
                except Exception: pass
                return
        _cand_pl = (locals().get('override_url') or (self.url_input.text if getattr(self, 'url_input', None) else '') or '').strip()
        if self.maybe_handle_playlist_url(_cand_pl): return
        url = (override_url or self.url_input.text).strip()
        if not url: self.status_lbl.text = "Pehle koi link daalo ya Browser kholo!"; return
        if url.startswith("http://"): url = "https://" + url[7:]
        _f_now = time.time()
        _f_key = (url, bool(custom_headers))
        if getattr(self, "_last_fetch_key", None) == _f_key and (_f_now - float(getattr(self, "_last_fetch_ts", 0.0))) < 1.8:
            return
        self._last_fetch_key = _f_key; self._last_fetch_ts = _f_now
        if hasattr(self, "_mark_clip_url_handled"):
            self._mark_clip_url_handled(url)
        self.last_url = url; self.last_headers = custom_headers; self.save_app_state()
        if self.active_download_count() == 0: self.status_lbl.text = "Qualities load ho rahi hain..."
        self.fetch_btn.disabled = True
        threading.Thread(target=self.fetch_formats, args=(url, "app", custom_headers, fallback_title, is_direct), daemon=True).start()

    def check_easy_setup(self):
        try:
            from kivy.clock import Clock as _SC
            def _run_setup(_dt):
                try:
                    act = autoclass('org.kivy.android.PythonActivity').mActivity
                    EasySetup = autoclass('com.clipflowapps.clipflowsaver.EasySetupHelper')
                    EasySetup.showIfNeeded(act)
                except Exception: pass
            _SC.schedule_once(_run_setup, 1.0)
        except Exception: pass

    def refresh_easy_setup(self):
        try:
            act = autoclass('org.kivy.android.PythonActivity').mActivity
            EasySetup = autoclass('com.clipflowapps.clipflowsaver.EasySetupHelper')
            EasySetup.onResume(act)
        except Exception: pass

    def open_whatsapp_status(self):
        try:
            Intent = autoclass('android.content.Intent')
            WAAct = autoclass('com.clipflowapps.clipflowsaver.WhatsAppStatusActivity')
            PythonActivity = autoclass('org.kivy.android.PythonActivity')
            act = PythonActivity.mActivity
            act.startActivity(Intent(act, WAAct))
        except Exception as e:
            show_toast(f'WA Status error: {e}')


    def open_downloads_library(self):
        try:
            Intent = autoclass('android.content.Intent')
            LibAct = autoclass('com.clipflowapps.clipflowsaver.DownloadsLibraryActivity')
            act = autoclass('org.kivy.android.PythonActivity').mActivity
            act.startActivity(Intent(act, LibAct))
        except Exception as e:
            try: show_toast(f"Downloads open error: {e}")
            except Exception: pass

    def open_downloading_tab(self):
        try:
            Intent = autoclass('android.content.Intent')
            LibAct = autoclass('com.clipflowapps.clipflowsaver.DownloadsLibraryActivity')
            act = autoclass('org.kivy.android.PythonActivity').mActivity
            it = Intent(act, LibAct)
            it.putExtra("open_tab", "downloading")
            act.startActivity(it)
        except Exception as e:
            try: show_toast(f"Downloading open error: {e}")
            except Exception: pass

    def _read_clipboard_url(self):
        txt = ""
        try:
            from kivy.core.clipboard import Clipboard
            txt = (_clean_clip_v89(Clipboard.paste()) or "").strip()
        except Exception:
            txt = ""
        if not txt:
            return ""
        m = re.search(r"https?://[^\s\]\)\"'<>]+", txt)
        return m.group(0).strip() if m else ""

    def _norm_clip_url(self, u):
        s = str(u or "").strip()
        if s.startswith("http://"):
            s = "https://" + s[7:]
        return s.rstrip("/")

    def _clip_state_paths(self):
        paths = []
        try:
            dd = self.get_safe_data_dir() if hasattr(self, "get_safe_data_dir") else ""
            if dd:
                paths.append(os.path.join(dd, ".mytube_clip_once.json"))
        except Exception:
            pass
        sf = getattr(self, "_clip_state_file", "")
        if sf and sf not in paths:
            paths.append(sf)
        return paths

    def _ensure_clip_history(self):
        if getattr(self, "_handled_clip_loaded", False):
            return
        self._handled_clip_loaded = True
        hist = []
        for fp in self._clip_state_paths():
            try:
                if os.path.exists(fp):
                    d = json.loads(open(fp, "r", encoding="utf-8").read())
                    for k in ("last_popup", "dismissed"):
                        v = self._norm_clip_url(d.get(k, ""))
                        if v and v not in hist:
                            hist.append(v)
                    for item in (d.get("handled") or []):
                        v = self._norm_clip_url(item)
                        if v and v not in hist:
                            hist.append(v)
            except Exception:
                pass
        for v in (getattr(self, "_last_popup_clip_url", ""), getattr(self, "_dismissed_clip_url", "")):
            nv = self._norm_clip_url(v)
            if nv and nv not in hist:
                hist.append(nv)
        self._handled_clip_urls = hist[-60:]

    def _mark_clip_url_handled(self, u):
        nu = self._norm_clip_url(u)
        if not nu:
            return
        self._ensure_clip_history()
        self._dismissed_clip_url = str(u or "").strip()
        self._last_popup_clip_url = str(u or "").strip()
        if nu in self._handled_clip_urls:
            self._handled_clip_urls.remove(nu)
        self._handled_clip_urls.append(nu)
        self._handled_clip_urls = self._handled_clip_urls[-60:]
        payload = json.dumps({
            "last_popup": self._last_popup_clip_url,
            "dismissed": self._dismissed_clip_url,
            "handled": self._handled_clip_urls,
        })
        for fp in self._clip_state_paths():
            try:
                open(fp, "w", encoding="utf-8").write(payload)
            except Exception:
                pass

    def check_clipboard_banner(self):
        try:
            if not getattr(self, "clip_banner", None):
                return
            self._ensure_clip_history()
            u = self._read_clipboard_url()
            nu = self._norm_clip_url(u)
            ok, platform = is_supported_media_url(u) if u else (False, "")
            cur = self._norm_clip_url((self.url_input.text or "").strip() if getattr(self, "url_input", None) else "")
            if (not u) or (not ok) or (nu == cur) or (nu in getattr(self, "_handled_clip_urls", [])) or (u == getattr(self, "_dismissed_clip_url", "")):
                self.clip_banner.height = 0
                self.clip_banner.padding = [0, 0, 0, 0]
                self.clip_banner.opacity = 0
                self.clip_banner.disabled = True
                return
            self._clip_detected_url = u
            short = re.sub(r"^https?://(www\.)?", "", u)[:30]
            self.clip_lbl.text = f"{platform}: {short}..."
            self.clip_banner.padding = [dp(10), dp(6), dp(8), dp(6)]
            self.clip_banner.height = dp(46)
            self.clip_banner.opacity = 1
            self.clip_banner.disabled = False
            self._mark_clip_url_handled(u)
            self._show_clipboard_detect_popup(u, platform)
        except Exception:
            pass

    def use_clipboard_banner(self):
        u = getattr(self, "_clip_detected_url", "")
        self.dismiss_clipboard_banner(u)
        if u and getattr(self, "url_input", None):
            self.url_input.text = u
            try:
                self.start_fetch_in_app(override_url=u)
            except Exception:
                pass

    def dismiss_clipboard_banner(self, url=None):
        try:
            target_u = url or getattr(self, "_clip_detected_url", "") or getattr(self, "_dismissed_clip_url", "")
            if target_u:
                self._mark_clip_url_handled(target_u)
            self._clip_detected_url = ""
            if getattr(self, "clip_banner", None):
                self.clip_banner.height = 0
                self.clip_banner.padding = [0, 0, 0, 0]
                self.clip_banner.opacity = 0
                self.clip_banner.disabled = True
        except Exception:
            pass


    def safe_paste_link(self):
        u = self._read_clipboard_url()
        if not u:
            try: show_toast("Clipboard mein koi link nahi mila.")
            except Exception: pass
            return
        ok, platform = is_supported_media_url(u)
        if not ok:
            try: show_toast("Unsupported link! Sirf YouTube, Insta, FB, TeraBox ya media link paste karein.")
            except Exception: pass
            return
        if getattr(self, "url_input", None) is not None:
            self.url_input.text = u
        self.dismiss_clipboard_banner(u)
        try: show_toast(f"{platform} link paste ho gaya!")
        except Exception: pass

    def _show_clipboard_detect_popup(self, u, platform):
        try:
            from kivy.core.window import Window as _Win
            from kivy.uix.modalview import ModalView as _MV
            from kivy.uix.popup import Popup
            for _w in list(_Win.children):
                if isinstance(_w, _MV):
                    return
            short = re.sub(r"^https?://(www\.)?", "", u)[:58]
            if ANDROID_READY:
                try:
                    _act = self._get_android_activity()
                    if _act is not None:
                        _hsb = autoclass('com.clipflowapps.clipflowsaver.HomeSheetBridge')
                        def _go_dl_nat(*_):
                            self.dismiss_clipboard_banner(u)
                            if getattr(self, "url_input", None) is not None:
                                self.url_input.text = u
                            try: self.start_fetch_in_app(override_url=u)
                            except Exception: pass
                        def _dismiss_nat(*_):
                            self.dismiss_clipboard_banner(u)
                        _l1 = OverlayClickListener(lambda: Clock.schedule_once(_go_dl_nat, 0))
                        _l2 = OverlayClickListener(lambda: Clock.schedule_once(_dismiss_nat, 0))
                        self._home_sheet_listeners = [_l1, _l2]
                        _hsb.showClipboardSheet(_act, JString(str(platform or "Media")), JString(short), _l1, _l2)
                        return
                except Exception:
                    pass
            box = BoxLayout(orientation="vertical", padding=dp(14), spacing=dp(10))
            lbl = Label(
                text=f"{platform} Link Detect Hua!\n\n{short}",
                halign="center",
                valign="middle",
                font_size="13sp",
            )
            lbl.bind(size=lambda w, s: setattr(w, "text_size", s))
            box.add_widget(lbl)

            dl_btn = Button(
                text="Download Options Kholo",
                size_hint_y=None,
                height=dp(46),
                background_color=(0.12, 0.56, 0.34, 1),
                font_size="14sp",
            )
            cancel_btn = Button(
                text="Band Karo",
                size_hint_y=None,
                height=dp(40),
                background_color=(0.28, 0.32, 0.38, 1),
                font_size="13sp",
            )
            box.add_widget(dl_btn)
            box.add_widget(cancel_btn)

            pop = Popup(
                title=f"{platform} Link Mila!",
                content=box,
                size_hint=(0.90, None),
                height=dp(245),
                auto_dismiss=False,
            )
            self._clip_detect_popup = pop

            def _go_dl(*_):
                pop.dismiss()
                self.dismiss_clipboard_banner(u)
                if getattr(self, "url_input", None) is not None:
                    self.url_input.text = u
                try:
                    self.start_fetch_in_app(override_url=u)
                except Exception:
                    pass

            def _dismiss_pop(*_):
                pop.dismiss()
                self.dismiss_clipboard_banner(u)

            dl_btn.bind(on_release=_go_dl)
            cancel_btn.bind(on_release=_dismiss_pop)
            pop.open()
        except Exception:
            pass

    def open_studio_tools(self):
        try:
            Intent = autoclass("android.content.Intent")
            StudioAct = autoclass("com.clipflowapps.clipflowsaver.StudioToolsActivity")
            act = autoclass("org.kivy.android.PythonActivity").mActivity
            intent = Intent(act, StudioAct)
            _ff_res = get_ffmpeg_bin()
            ff_bin, ff_lib = (_ff_res[0], _ff_res[1]) if isinstance(_ff_res, (tuple, list)) and len(_ff_res) >= 2 else (_ff_res, '')
            if ff_bin:
                intent.putExtra("ffmpeg_bin", str(ff_bin))
            if ff_lib:
                intent.putExtra("lib_dir", str(ff_lib))
            act.startActivity(intent)
        except Exception as e:
            try: show_toast(f"Studio open error: {e}")
            except Exception: pass

    def open_private_locker(self):
        try:
            Intent = autoclass("android.content.Intent")
            LockAct = autoclass("com.clipflowapps.clipflowsaver.PrivateLockerActivity")
            act = autoclass("org.kivy.android.PythonActivity").mActivity
            act.startActivity(Intent(act, LockAct))
        except Exception as e:
            try: show_toast(f"Locker open error: {e}")
            except Exception: pass

    def open_security_settings(self):
        try:
            Intent = autoclass("android.content.Intent")
            SecAct = autoclass("com.clipflowapps.clipflowsaver.SecuritySettingsActivity")
            act = autoclass("org.kivy.android.PythonActivity").mActivity
            act.startActivity(Intent(act, SecAct))
        except Exception as e:
            try: show_toast(f"Security settings error: {e}")
            except Exception: pass

    def cancel_playlist_queue(self):
        try:
            if getattr(self, "_playlist_cancel", None):
                self._playlist_cancel.set()
        except Exception:
            pass

    def maybe_handle_playlist_url(self, url):
        try:
            u = (url or "").strip()
            if not u or u == getattr(self, "_bypass_playlist_url", ""):
                self._bypass_playlist_url = ""
                return False
            low = u.lower()
            if not (("youtube.com" in low or "youtu.be" in low) and "list=" in low):
                return False
            m_list = re.search(r"[?&]list=([A-Za-z0-9_-]+)", u)
            if not m_list:
                return False
            lid = m_list.group(1)
            if lid.upper() in ("WL", "LL") or lid.startswith("RD"):
                return False
            if "/playlist" in low:
                self.open_playlist_picker(u)
                return True
            from kivy.uix.popup import Popup
            box = BoxLayout(orientation="vertical", padding=dp(14), spacing=dp(10))
            lbl = Label(text="Is link mein poori YouTube Playlist hai.\nKya download karna hai?", halign="center", valign="middle")
            lbl.bind(size=lambda w, s: setattr(w, "text_size", s))
            box.add_widget(lbl)
            pop = Popup(title="Playlist Mili!", content=box, size_hint=(0.88, None), height=dp(220))
            b1 = Button(text="Poori Playlist Dekho", size_hint_y=None, height=dp(44), background_color=(0.12, 0.48, 0.78, 1))
            b2 = Button(text="Sirf Yeh 1 Video", size_hint_y=None, height=dp(44), background_color=(0.22, 0.34, 0.28, 1))
            def _go_pl(*_):
                pop.dismiss()
                self.open_playlist_picker(f"https://www.youtube.com/playlist?list={lid}")
            def _go_one(*_):
                pop.dismiss()
                self._bypass_playlist_url = u
                self.start_fetch_in_app(override_url=u)
            b1.bind(on_release=_go_pl)
            b2.bind(on_release=_go_one)
            box.add_widget(b1)
            box.add_widget(b2)
            pop.open()
            return True
        except Exception:
            return False

    def open_playlist_picker(self, pl_url):
        from kivy.uix.popup import Popup
        from kivy.uix.scrollview import ScrollView
        root = BoxLayout(orientation="vertical", padding=dp(10), spacing=dp(8))
        info_lbl = Label(text="Playlist load ho rahi hai...", size_hint_y=None, height=dp(36), font_size="13sp")
        root.add_widget(info_lbl)

        state = {"mode": "720", "entries": [], "selected": set(), "btns": {}}

        q_row = BoxLayout(orientation="horizontal", spacing=dp(6), size_hint_y=None, height=dp(38))
        q_btns = {}
        for key, lbl_txt in (("1080", "1080p"), ("720", "720p"), ("480", "480p"), ("mp3", "MP3")):
            qb = Button(text=lbl_txt, font_size="12sp")
            q_btns[key] = qb
            q_row.add_widget(qb)

        def refresh_q():
            for k, b in q_btns.items():
                b.background_color = (0.12, 0.55, 0.85, 1) if state["mode"] == k else (0.20, 0.24, 0.30, 1)

        for k, b in q_btns.items():
            b.bind(on_release=lambda _, kk=k: (state.__setitem__("mode", kk), refresh_q()))
        refresh_q()
        root.add_widget(q_row)

        sv = ScrollView(size_hint=(1, 1))
        list_box = BoxLayout(orientation="vertical", spacing=dp(6), size_hint_y=None)
        list_box.bind(minimum_height=list_box.setter("height"))
        sv.add_widget(list_box)
        root.add_widget(sv)

        act_row = BoxLayout(orientation="horizontal", spacing=dp(8), size_hint_y=None, height=dp(44))
        sel_all_btn = Button(text="Sab Hatao", size_hint_x=0.35, background_color=(0.28, 0.32, 0.38, 1), font_size="12sp")
        dl_btn = Button(text="Download (0)", size_hint_x=0.65, background_color=(0.15, 0.58, 0.30, 1), font_size="13sp")
        dl_btn.disabled = True
        act_row.add_widget(sel_all_btn)
        act_row.add_widget(dl_btn)
        root.add_widget(act_row)

        close_btn = Button(text="Band Karo", size_hint_y=None, height=dp(38), background_color=(0.30, 0.34, 0.38, 1))
        root.add_widget(close_btn)

        pop = Popup(title="YouTube Playlist Downloader", content=root, size_hint=(0.94, 0.88))
        close_btn.bind(on_release=lambda *_: pop.dismiss())

        def refresh_counts():
            cnt = len(state["selected"])
            dl_btn.text = f"Download ({cnt})"
            dl_btn.disabled = (cnt == 0)
            sel_all_btn.text = "Sab Hatao" if cnt == len(state["entries"]) and cnt > 0 else "Sab Chuno"

        def toggle_idx(idx):
            if idx in state["selected"]:
                state["selected"].discard(idx)
            else:
                state["selected"].add(idx)
            e = state["entries"][idx]
            b = state["btns"].get(idx)
            if b:
                mark = "[OK]" if idx in state["selected"] else "[  ]"
                b.text = f"{mark} {idx+1}. {e['title'][:46]}"
                b.background_color = (0.14, 0.36, 0.24, 1) if idx in state["selected"] else (0.18, 0.20, 0.26, 1)
            refresh_counts()

        def on_sel_all(*_):
            if len(state["selected"]) == len(state["entries"]):
                state["selected"].clear()
            else:
                state["selected"] = set(range(len(state["entries"])))
            for idx, e in enumerate(state["entries"]):
                b = state["btns"].get(idx)
                if b:
                    mark = "[OK]" if idx in state["selected"] else "[  ]"
                    b.text = f"{mark} {idx+1}. {e['title'][:46]}"
                    b.background_color = (0.14, 0.36, 0.24, 1) if idx in state["selected"] else (0.18, 0.20, 0.26, 1)
            refresh_counts()

        sel_all_btn.bind(on_release=on_sel_all)

        def on_start_dl(*_):
            chosen = [state["entries"][i] for i in sorted(state["selected"])]
            mode = state["mode"]
            pop.dismiss()
            if chosen:
                self.start_playlist_queue(chosen, mode)

        dl_btn.bind(on_release=on_start_dl)
        pop.open()

        def _fetch():
            try:
                import yt_dlp
                opts = {"extract_flat": "in_playlist", "quiet": True, "no_warnings": True, "skip_download": True}
                with yt_dlp.YoutubeDL(opts) as ydl:
                    info = ydl.extract_info(pl_url, download=False) or {}
                raw_entries = info.get("entries") or []
                clean = []
                for e in raw_entries:
                    if not isinstance(e, dict):
                        continue
                    vid = e.get("id") or ""
                    u = e.get("url") or (f"https://www.youtube.com/watch?v={vid}" if vid else "")
                    if u and not u.startswith("http"):
                        u = f"https://www.youtube.com/watch?v={u}"
                    if not u:
                        continue
                    t = (e.get("title") or f"Video {len(clean)+1}").strip()
                    if t.lower() in ("[deleted video]", "[private video]"):
                        continue
                    clean.append({"url": u, "title": t, "thumb": extract_yt_thumb_fallback(u)})
                pl_title = (info.get("title") or "YouTube Playlist")[:38]

                def _fill(_dt):
                    if not clean:
                        info_lbl.text = "Playlist mein koi public video nahi mila."
                        return
                    state["entries"] = clean
                    state["selected"] = set(range(len(clean)))
                    info_lbl.text = f"{pl_title} ({len(clean)} videos)"
                    for idx, item in enumerate(clean):
                        rb = Button(
                            text=f"[OK] {idx+1}. {item['title'][:46]}",
                            size_hint_y=None,
                            height=dp(44),
                            halign="left",
                            valign="middle",
                            font_size="12sp",
                            background_color=(0.14, 0.36, 0.24, 1),
                        )
                        rb.bind(size=lambda w, s: setattr(w, "text_size", (s[0] - dp(16), s[1])))
                        rb.bind(on_release=lambda _, ii=idx: toggle_idx(ii))
                        state["btns"][idx] = rb
                        list_box.add_widget(rb)
                    refresh_counts()
                Clock.schedule_once(_fill, 0)
            except Exception as ex:
                Clock.schedule_once(lambda _dt, m=str(ex)[:70]: setattr(info_lbl, "text", f"Playlist load error: {m}"), 0)

        threading.Thread(target=_fetch, daemon=True).start()

    def start_playlist_queue(self, entries, mode):
        self._playlist_cancel = threading.Event()
        try:
            show_toast(f"Playlist shuru: {len(entries)} items ({mode.upper()})")
        except Exception:
            pass

        def _worker():
            import yt_dlp
            total = len(entries)
            done = 0
            kind = "audio" if mode == "mp3" else "video"
            ffmpeg_bin, lib_dir = get_ffmpeg_bin()
            if lib_dir:
                os.environ["LD_LIBRARY_PATH"] = f"{lib_dir}:{os.environ.get('LD_LIBRARY_PATH', '')}".strip(":")
            out_dir = os.path.join("/sdcard/Download/MyTube", "MP3" if kind == "audio" else "Video")
            os.makedirs(out_dir, exist_ok=True)
            svc_cls = None
            act = None
            try:
                act = autoclass("org.kivy.android.PythonActivity").mActivity
                svc_cls = autoclass("com.clipflowapps.clipflowsaver.DownloadKeepAliveService")
            except Exception:
                pass
            pl_jid = 900
            def _pl_ui_start(*_):
                if getattr(self, "stop_btn", None) is not None:
                    self.stop_btn.text = f"Stop Playlist ({total})"
                    self.stop_btn.height = dp(44); self.stop_btn.opacity = 1; self.stop_btn.disabled = False
                self.set_status(f"Playlist 1/{total} shuru ho rahi hai...")
            Clock.schedule_once(_pl_ui_start, 0)
            update_fg_download_notification(f"MyTube Playlist (0/{total})", "Starting playlist...", progress=0, show_stop=True)

            for idx, item in enumerate(entries, 1):
                if self._playlist_cancel.is_set():
                    break
                title = item["title"]
                u = item["url"]
                th = item.get("thumb") or extract_yt_thumb_fallback(u)
                safe_t = re.sub(r'[\\/:*?"<>|\n\r]+', "_", title).strip()[:60] or f"Track_{idx}"
                msg = f"Playlist {idx}/{total}: {safe_t[:28]}"
                Clock.schedule_once(lambda _dt, m=msg: self.set_status(m), 0)
                pct_pl = int((idx - 1) * 100 / max(1, total))
                update_fg_download_notification(f"Playlist ({idx}/{total})", safe_t[:36], progress=pct_pl, show_stop=True)
                if svc_cls and act:
                    try: svc_cls.notifyJobProgress(act, pl_jid, f"Playlist ({idx}/{total})", safe_t[:36], pct_pl)
                    except Exception: pass

                saved_paths = []
                def _hook(d):
                    if self._playlist_cancel.is_set():
                        raise RuntimeError("Playlist cancelled")
                    if d.get("status") == "finished" and d.get("filename"):
                        saved_paths.append(d["filename"])

                opts = {
                    "quiet": True,
                    "no_warnings": True,
                    "noplaylist": True,
                    "outtmpl": os.path.join(out_dir, f"{safe_t}.%(ext)s"),
                    "progress_hooks": [_hook],
                }
                if ffmpeg_bin:
                    opts["ffmpeg_location"] = os.path.dirname(ffmpeg_bin)
                if kind == "audio":
                    opts["format"] = "bestaudio/best"
                    opts["postprocessors"] = [{"key": "FFmpegExtractAudio", "preferredcodec": "mp3", "preferredquality": "320"}]
                    opts["postprocessor_args"] = ["-threads", "0", "-compression_level", "9"]
                else:
                    h_lim = int(mode) if mode.isdigit() else 720
                    opts["format"] = f"bestvideo[height<={h_lim}]+bestaudio/best[height<={h_lim}]/best"
                    opts["merge_output_format"] = "mp4"

                try:
                    with yt_dlp.YoutubeDL(opts) as ydl:
                        ydl.download([u])
                    cand = os.path.join(out_dir, f"{safe_t}.{'mp3' if kind == 'audio' else 'mp4'}")
                    if not os.path.isfile(cand) and saved_paths:
                        cand = saved_paths[-1]
                    if os.path.isfile(cand):
                        auto_sort_mytube_file(cand, kind, th, u, embed_art=True)
                    done += 1
                except Exception:
                    if self._playlist_cancel.is_set():
                        break

            if svc_cls and act:
                try: svc_cls.cancelJobNotif(act, pl_jid)
                except Exception: pass
            if self.active_download_count() == 0:
                stop_fg_download_service()
            final_msg = f"Playlist complete: {done}/{total} saved!" if not self._playlist_cancel.is_set() else f"Playlist ruk gayi ({done}/{total} saved)"
            self.refresh_multi_dl_ui()
            Clock.schedule_once(lambda _dt, m=final_msg: self.set_status(m), 0.1)
            try: show_toast(final_msg)
            except Exception: pass

        threading.Thread(target=_worker, daemon=True).start()

    def check_app_update(self):
        try:
            act = autoclass('org.kivy.android.PythonActivity').mActivity
            Upd = autoclass('com.clipflowapps.clipflowsaver.AutoUpdateManager')
            Upd.checkManual(act)
        except Exception as e:
            try: show_toast(f'Update check error: {e}')
            except Exception: pass

    def init_auto_updater(self):
        try:
            act = autoclass('org.kivy.android.PythonActivity').mActivity
            Upd = autoclass('com.clipflowapps.clipflowsaver.AutoUpdateManager')
            Upd.initAndCheck(act)
        except Exception: pass

    def _show_update_popup(self, tag, notes, apk_url):
        from kivy.uix.popup import Popup
        box = BoxLayout(orientation="vertical", padding=dp(14), spacing=dp(10))
        lbl = Label(text=f"Naya Update {tag} Available Hai!\n\n{notes}", halign="center", valign="middle")
        lbl.bind(size=lambda w, s: setattr(w, "text_size", s))
        box.add_widget(lbl)
        dl_btn = Button(text=f"Download {tag} APK", size_hint_y=None, height=dp(44), background_color=(0.14, 0.56, 0.30, 1))
        close_btn = Button(text="Baad Mein", size_hint_y=None, height=dp(40), background_color=(0.28, 0.32, 0.38, 1))
        box.add_widget(dl_btn)
        box.add_widget(close_btn)
        pop = Popup(title="MyTube Update", content=box, size_hint=(0.88, None), height=dp(270))
        close_btn.bind(on_release=lambda *_: pop.dismiss())

        def _do_download(*_):
            dl_btn.disabled = True
            dl_btn.text = "Downloading..."
            def _bg():
                import urllib.request
                out_path = f"/sdcard/Download/MyTube_{tag}.apk"
                try:
                    req = urllib.request.Request(apk_url, headers={"User-Agent": "MyTube-App"})
                    with urllib.request.urlopen(req, timeout=60) as resp, open(out_path, "wb") as fp:
                        tot = int(resp.headers.get("Content-Length") or 0)
                        got = 0
                        while True:
                            ch = resp.read(65536)
                            if not ch: break
                            fp.write(ch); got += len(ch)
                            if tot > 0:
                                pct = int(got * 100 / tot)
                                Clock.schedule_once(lambda _dt, p=pct: setattr(dl_btn, "text", f"Downloading {p}%"), 0)
                    Clock.schedule_once(lambda _dt: (pop.dismiss(), show_toast(f"Saved: Download/MyTube_{tag}.apk — tap karke install karein!")), 0)
                    try:
                        _MSC = autoclass("android.media.MediaScannerConnection")
                        _PA = autoclass("org.kivy.android.PythonActivity").mActivity
                        if _PA:
                            _MSC.scanFile(_PA, [out_path], ["application/vnd.android.package-archive"], None)
                    except Exception:
                        pass
                except Exception as ex:
                    Clock.schedule_once(lambda _dt, m=str(ex)[:50]: (setattr(dl_btn, "disabled", False), setattr(dl_btn, "text", "Retry"), show_toast(f"Download fail: {m}")), 0)
            threading.Thread(target=_bg, daemon=True).start()

        dl_btn.bind(on_release=_do_download)
        pop.open()

    def _orig_fetch_formats(self, url, target_ui="app", custom_headers=None, fallback_title="", is_direct=False):
        if target_ui == "overlay": time.sleep(0.05)
        is_yt = ("youtube.com" in url.lower() or "youtu.be" in url.lower())
        is_ig = ("instagram.com" in url.lower() or "instagr.am" in url.lower())
        _ig_wv_ck_top = ""
        if is_ig:
            try: url = resolve_instagram_share_url(url)
            except Exception: pass
            try: _ig_wv_ck_top = get_webview_cookie_header('https://www.instagram.com/') or ""
            except Exception: _ig_wv_ck_top = ""
            candidates = ["ig_anon", "ig_cookie"] if _ig_wv_ck_top else ["ig_anon"]
        else:
            candidates = [None, ["android_sdkless"]] if is_yt else [None]
        best_result = None; last_err = None

        if _cloud_share_kind(url) and target_ui != "browser":
            try:
                _cloud_fast = _extract_cloud_no_login_v217(url, custom_headers)
            except Exception:
                _cloud_fast = None
            if _cloud_fast:
                _ct_v, _cth_v, _cv_v, _ca_v, _chdrs_v = _cloud_fast
                if _chdrs_v:
                    custom_headers = dict(_chdrs_v)
                best_result = ((1 if len(_ca_v) > 0 else 0, len(_cv_v), len(_ca_v)), _ct_v, _cth_v, _cv_v, _ca_v, None)

        if (not best_result) and _is_suno_url_v309(url) and target_ui != "browser":
            try: _suno_fast = _extract_suno_direct_v309(url, custom_headers)
            except Exception: _suno_fast = None
            if _suno_fast:
                _st_v, _sth_v, _sv_v, _sa_v, _shdrs_v = _suno_fast
                if _shdrs_v: custom_headers = dict(_shdrs_v)
                best_result = ((1 if len(_sa_v) > 0 else 0, len(_sv_v), len(_sa_v)), _st_v, _sth_v, _sv_v, _sa_v, None)

        for idx, client in enumerate([] if best_result else candidates):
            try:
                opts = {"quiet": True, "no_warnings": True, "noplaylist": True, "nocheckcertificate": True, "skip_download": True, "ignore_no_formats_error": True, "socket_timeout": 8, "retries": 0, "extractor_retries": 0, "logger": SilentLogger()}
                if custom_headers: opts["http_headers"] = dict(custom_headers)
                if is_yt: opts["extractor_args"] = {"youtube": {"skip": ["hls", "dash", "translated_subs"]}}
                if client is not None and not is_ig: opts["extractor_args"] = {"youtube": {"player_client": client, "skip": ["hls", "dash", "translated_subs"]}}
                if is_ig:
                    # PLACEHOLDER_URL_GUARD_V89
                    if any(ch in str(url or '') for ch in ('{', '}', '<', '>')):
                        raise RuntimeError('Galat code/placeholder link hai. Clear dabakar asli link paste karein.')
                    opts['nocheckcertificate'] = True
                    opts['retries'] = 0
                    opts['extractor_retries'] = 0
                    opts['socket_timeout'] = 8
                    if '/p/' in str(url).lower() and not any(k in str(url).lower() for k in ('/reel/', '/reels/', '/tv/')):
                        raise RuntimeError('IG_FAST_PATH_V87')
                    _ig_hdrs = opts.setdefault('http_headers', {})
                    _ig_hdrs.setdefault('User-Agent', 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36')
                    _ig_hdrs['X-IG-App-ID'] = '936619743392459'
                    if client == 'ig_cookie' and _ig_wv_ck_top:
                        _ig_hdrs['Cookie'] = _ig_wv_ck_top
                        _m_cs = re.search(r'(?:^|;\s*)csrftoken=([^;]+)', _ig_wv_ck_top)
                        if _m_cs:
                            _ig_hdrs['X-CSRFToken'] = _m_cs.group(1).strip()
                        _ig_ck_file = write_instagram_cookiefile()
                        if _ig_ck_file:
                            opts['cookiefile'] = _ig_ck_file
                try:
                    if is_yt and client is None and not custom_headers:
                        info = _extract_yt_fast_reused_v179(url)
                    else:
                        with yt_dlp.YoutubeDL(opts) as ydl: info = ydl.extract_info(url, download=False)
                finally:
                    if opts.get('cookiefile'): wipe_instagram_cookiefile(opts.get('cookiefile'))
                if isinstance(info, dict) and info.get("entries"):
                    entries = [e for e in info["entries"] if isinstance(e, dict)]
                    if entries: info = entries[0]
                merged_hdrs = {}
                if isinstance(info.get("http_headers"), dict): merged_hdrs.update(info.get("http_headers"))
                if custom_headers: merged_hdrs.update(custom_headers)
                v_items, mp3_items = parse_formats(info.get("formats", []), info.get("duration", 0), merged_hdrs or None, info_obj=info)
                score = (1 if len(mp3_items) > 0 else 0, len(v_items), len(mp3_items))
                if (len(v_items) + len(mp3_items)) > 0 and (not best_result or score > best_result[0]):
                    t_title = info.get("title") or fallback_title or "Web Video"
                    if t_title.lower() in ("index", "master", "playlist", "video") and fallback_title: t_title = fallback_title
                    best_result = (score, t_title, info.get("thumbnail", ""), v_items, mp3_items, (None if is_ig else client))
                if is_ig:
                    if len(v_items) >= 1 and len(mp3_items) >= 1: break
                elif (len(v_items) >= 1) or (len(mp3_items) >= 1):
                    break
            except Exception as e:
                last_err = ('Instagram post load nahi ho payi, Dubara Try karein.' if 'IG_FAST_PATH_V87' in str(e) else str(e))
                if idx == 0 and is_yt: pass

        if (not best_result) and is_direct:
            lu = url.lower(); ext = "webm" if ".webm" in lu else ("mp3" if ".mp3" in lu else ("m4a" if ".m4a" in lu else "mp4"))
            sz = probe_url_size(url, custom_headers)
            v_items = [] if ext in ("mp3", "m4a") else [("v", f"Video Direct {ext.upper()}{fmt_size(sz)}", "__direct__", False, None, ext, 0)]
            mp3_items = [("mp3", f"MP3 {kbps}k", "__direct__", False, None, "mp3", kbps) for kbps in (320, 256, 192, 128)]
            best_result = ((len(v_items), len(mp3_items)), fallback_title or "Web Video", "", v_items, mp3_items, None)

        if (not best_result) and (not is_yt) and (not is_ig) and (not _cloud_share_kind(url)) and target_ui != "browser":
            try:
                _wv_res = _extract_web_video_html_v218(url, custom_headers)
            except Exception:
                _wv_res = None
            if _wv_res:
                _wt, _wth, _wv, _wa, _wh = _wv_res
                if _wh:
                    custom_headers = dict(_wh)
                best_result = ((1 if len(_wa) > 0 else 0, len(_wv), len(_wa)), _wt, _wth, _wv, _wa, None)
        if not best_result:
            _pt, _pitems = (('', []) if ('instagram.com' in str(url).lower() or 'instagr.am' in str(url).lower() or (bool(_cloud_share_kind(url)) and not any(str(url).lower().split('?', 1)[0].endswith(_e) for _e in DIRECT_MEDIA_EXTS)) or _looks_like_video_page_v218(url)) else probe_photo_or_pdf(url, custom_headers))
            if _pitems:
                _v_photo, _a_probe = [], []
                for (lbl, u, ext) in _pitems:
                    _el = str(ext or '').lower()
                    if _el in ('mp3', 'm4a', 'm4', 'm4b', 'm4r', 'aac', 'wav', 'ogg', 'opus', 'flac'):
                        _a_probe.append(('audio', lbl, f'__file__|{_el}|{u}', False, None, _el, 0))
                    elif _el in ('mp4', 'mkv', 'webm', 'mov', 'm4v'):
                        _v_photo.append(('video', lbl, f'__file__|{_el}|{u}', False, None, _el, 0))
                    elif _el in ('jpg', 'jpeg', 'png', 'webp', 'gif'):
                        _v_photo.append(('photo', lbl, f'__file__|{_el}|{u}', False, None, _el, 0))
                    else:
                        _v_photo.append(('file', lbl, f'__file__|{_el}|{u}', False, None, _el, 0))
                best_result = ((1 if len(_a_probe) > 0 else 0, len(_v_photo), len(_a_probe)), _pt or 'Media', '', _v_photo, _a_probe, custom_headers or {})
        _ig_ok = False
        _keep_ig_ytdlp = bool(
            best_result
            and isinstance(best_result, tuple)
            and len(best_result) >= 5
            and len(best_result[3]) > 0
            and (len(best_result[4]) > 0 or any(bool(x[3]) for x in best_result[3]))
        )
        if (not _keep_ig_ytdlp) and ('instagram.com' in str(url).lower() or 'instagr.am' in str(url).lower()):
            try:
                _ig_photos = extract_instagram_photos(url)
            except Exception:
                _ig_photos = []
            if not _ig_photos:
                try:
                    _ig_photos = _extract_instagram_fallback_v174(url)
                except Exception:
                    _ig_photos = []
            if _ig_photos:
                _v_photo = []
                _a_photo = []
                for _lbl, _ext, _u in _ig_photos:
                    _el = str(_ext or '').lower()
                    if _el in ('m4a', 'mp3', 'aac', 'opus', 'wav', 'ogg'):
                        _a_photo.append(('audio', _lbl, f'__file__|{_ext}|{_u}', False, None, _ext, 0))
                    elif _el in ('mp4', 'mkv', 'webm', 'mov'):
                        _v_photo.append(('video', _lbl, f'__file__|{_ext}|{_u}', False, None, _ext, 0))
                    else:
                        _v_photo.append(('photo', _lbl, f'__file__|{_ext}|{_u}', False, None, _ext, 0))
                _nv = sum(1 for _x in _v_photo if _x[0] == 'video')
                _np = sum(1 for _x in _v_photo if _x[0] == 'photo')
                _na = len(_a_photo)
                if _np > 0 and _nv == 0:
                    _pt = (f'Instagram Photos ({_np})' if _np > 1 else 'Instagram Photo') + (' + Song' if _na > 0 else '')
                elif _nv > 0 and _np == 0:
                    _pt = f'Instagram Videos ({_nv})' if _nv > 1 else 'Instagram Video'
                elif _nv > 0 and _np > 0:
                    _pt = f'Instagram Media ({_nv + _np})' + (' + Song' if _na > 0 else '')
                else:
                    _pt = 'Instagram Song'
                _v_photo = _dedup_photo_entries_v171(_v_photo, lambda _x: (str(_x[2]).split('|', 2)[2] if len(_x) > 2 and str(_x[2]).startswith('__file__|') and str(_x[2]).count('|') >= 2 else (_x[5] if len(_x) > 5 else '')))
                if len(_v_photo) >= 2:
                    _bid = f'ig_{int(time.time() * 1000)}'
                    _BATCH_STORE_V85[_bid] = [(_x[5], str(_x[2]).split('|', 2)[2]) for _x in _v_photo if str(_x[2]).startswith('__file__|')]
                    _BATCH_STORE_V85[_bid] = _dedup_photo_entries_v171(_BATCH_STORE_V85[_bid], lambda _it: (_it[1] if isinstance(_it, (tuple, list)) and len(_it) > 1 else (_it[0] if isinstance(_it, (tuple, list)) and len(_it) > 0 else _it)))
                    if len(_BATCH_STORE_V85) > 12:
                        for _ok in list(_BATCH_STORE_V85.keys())[:-6]: _BATCH_STORE_V85.pop(_ok, None)
                    _blbl = f'Sab Photos Download Karo ({len(_v_photo)})' if _nv == 0 else f'Sab Media Download Karo ({len(_v_photo)})'
                    _v_photo.insert(0, ('batch', _blbl, f'__batch__|{_bid}', False, None, 'jpg', 0))
                if _v_photo or _a_photo:
                    best_result = ((len(_v_photo), len(_a_photo)), _pt, '', _v_photo, _a_photo, custom_headers or {})
                    _ig_ok = True
        _cloud_name = _cloud_share_kind(url) or ("Web Video" if _looks_like_video_page_v218(url) else "")
        if _cloud_name and (not best_result) and target_ui != "browser":
            def _launch_cloud_browser(_u=url, _nm=_cloud_name):
                if self.active_download_count() == 0:
                    try: stop_fg_download_service()
                    except Exception: pass
                try: self.dismiss_native_overlay()
                except Exception: pass
                self.set_status(f"{_nm} Browser mein khul raha hai — Play ya Download dabao!", True)
                show_toast(f"{_nm}: Play ya Download button tap karo!")
                open_sniffer_browser(_u, keep_session=True)
            Clock.schedule_once(lambda *_: _launch_cloud_browser(), 0)
            return
        if not _ig_ok:
            if not best_result:
                err = (last_err or "Failed to load")[:140]
                if target_ui == "browser":
                    if BrowserSnifferCls is not None: BrowserSnifferCls.showBrowserToast(f"Load nahi ho paya: {err[:60]}")
                elif target_ui == "overlay":
                    if self.active_download_count() == 0: stop_fg_download_service()
                    if ('instagram.com' in str(url).lower() or 'instagr.am' in str(url).lower()) and any(k in str(err).lower() for k in ("isn't available to everyone", 'certain audiences', 'login required', 'rate-limit', 'empty media response', 'without being logged')):
                        err = ('Instagram ne is video ko bina login ke Jio IP par block kiya hai. Thodi der baad Dubara Try karein.' if 'sessionid=' not in get_webview_cookie_header('https://www.instagram.com/') else err)
                    self.show_native_overlay("Load nahi ho paya", err, is_loading=True, move_back=False, retry_url=url)
                else:
                    Clock.schedule_once(lambda *_: self.set_status(f"Error: {err}", True))
                return

        _, title, thumb, v_items, mp3_items, used_client = best_result
        all_items = v_items + mp3_items; meta = _build_media_meta_v84(v_items, mp3_items)
        self.last_url, self.last_title, self.last_thumb = url, title, thumb
        self.last_items = [list(x) for x in all_items]; self.last_client, self.last_meta, self.last_headers = used_client, meta, custom_headers
        self.save_app_state()

        if target_ui == "browser" and BrowserSnifferCls is not None:
            self._browser_fetch_cache = {"url": url, "title": title, "items": all_items, "used_client": used_client, "headers": custom_headers}
            BrowserSnifferCls.showFetchedQualities(title, meta, json.dumps([x[1] for x in all_items]))
        elif target_ui == "overlay" and can_draw_overlays():
            Clock.schedule_once(lambda *_: self.set_status("Quality chuno!", True))
            self.show_native_overlay(title, meta, items=all_items, url=url, used_client=used_client, is_loading=False, move_back=False, custom_headers=custom_headers)
        else:
            if self.active_download_count() == 0: stop_fg_download_service()
            Clock.schedule_once(lambda *_: self.show_quality_popup(url, title, thumb, all_items, used_client, meta, custom_headers=custom_headers))

    def set_status(self, msg, enable_btn=False):
        if self.active_download_count() == 0:
            _m = str(msg or "").strip()
            _ml = _m.lower()
            if (not _m) or _ml.startswith("ready") or ("link paste karo" in _ml) or ("quality chuno" in _ml) or ("stop kar diya" in _ml):
                self.status_lbl.text = ""
                self.status_lbl.height = 0
                self.status_lbl.opacity = 0
            else:
                self.status_lbl.text = _m
                self.status_lbl.height = dp(38)
                self.status_lbl.opacity = 1
        if enable_btn: self.fetch_btn.disabled = False

    def show_quality_popup(self, url, title, thumb, items, used_client, meta, custom_headers=None):
        self.fetch_btn.disabled = False
        self.reopen_btn.height = dp(48); self.reopen_btn.opacity = 1; self.reopen_btn.disabled = False
        if self.active_download_count() == 0: self.set_status("")
        if ANDROID_READY and items:
            try:
                _act = self._get_android_activity()
                if _act is not None:
                    _hsb = autoclass('com.clipflowapps.clipflowsaver.HomeSheetBridge')
                    _norm_items = []
                    _j_list = []
                    for _raw_q in items:
                        _tq = tuple(_raw_q)
                        if len(_tq) < 7: _tq = _tq + (None,) * (7 - len(_tq))
                        _norm_items.append(_tq[:7])
                        _j_list.append({"k": str(_tq[0] or "v"), "l": str(_tq[1] or "Download")})
                    def _on_pick_native():
                        try:
                            _idx = int(_hsb.getLastPickedIndex())
                        except Exception:
                            _idx = -1
                        if 0 <= _idx < len(_norm_items):
                            _k, _lbl, _fid, _nm, _afid, _oe, _br = _norm_items[_idx]
                            self.start_download_bg(url, _k, _fid, _nm, _afid, _oe, _br, title, used_client, from_overlay=False, custom_headers=custom_headers)
                            show_toast("Turbo download shuru ho gaya...")
                    _pick_lst = OverlayClickListener(lambda: Clock.schedule_once(lambda *_: _on_pick_native(), 0))
                    self._home_sheet_listeners = [_pick_lst]
                    _hsb.showQualitySheet(
                        _act,
                        JString(str(title or "Quality Chuno")[:90]),
                        JString(str(meta or "")),
                        JString(str(thumb or "")),
                        JString(json.dumps(_j_list)),
                        _pick_lst,
                    )
                    return
            except Exception:
                pass
        box = BoxLayout(orientation="vertical", spacing=dp(8), padding=dp(12))
        if thumb: box.add_widget(AsyncImage(source=thumb, size_hint_y=None, height=dp(145)))
        t_lbl = Label(text=title[:70], size_hint_y=None, height=dp(44), font_size="14sp", halign="center")
        t_lbl.bind(size=t_lbl.setter("text_size")); box.add_widget(t_lbl)
        box.add_widget(Label(text=meta, size_hint_y=None, height=dp(24), font_size="12sp", color=(0.7, 0.7, 0.7, 1)))
        scroll = ScrollView(do_scroll_x=False, do_scroll_y=True, scroll_timeout=1000, scroll_distance=dp(8), bar_width=dp(6), scroll_type=["content", "bars"])
        list_box = BoxLayout(orientation="vertical", spacing=dp(10), size_hint_y=None)
        list_box.bind(minimum_height=list_box.setter("height"))
        popup = Popup(title="Quality Chuno (Video & MP3)", content=box, size_hint=(0.95, 0.90))
        for kind, label_text, fid, needs_merge, audio_fid, out_ext, bitrate in items:
            btn = ScrollSafeButton(text=label_text, size_hint_y=None, height=dp(54), background_color=(0.1, 0.55, 0.9, 1) if kind == "v" else (0.1, 0.65, 0.3, 1), font_size="15sp", bold=True)
            btn.bind(on_release=lambda _, k=kind, f_id=fid, nm=needs_merge, a_id=audio_fid, oe=out_ext, br=bitrate, t=title, ch=custom_headers: (popup.dismiss(), self.start_download_bg(url, k, f_id, nm, a_id, oe, br, t, used_client, from_overlay=False, custom_headers=ch)))
            list_box.add_widget(btn)
        scroll.add_widget(list_box); box.add_widget(scroll)
        close_btn = Button(text="Band Karo", size_hint_y=None, height=dp(50), font_size="15sp")
        close_btn.bind(on_release=popup.dismiss); box.add_widget(close_btn); popup.open()

    def _resume_jobs_path_v309(self):
        return os.path.join(self.get_safe_data_dir(), "pending_dl_resume_v309.json")

    def _persist_resume_job_v309(self, idem_id, rec=None, remove=False):
        try:
            fp = self._resume_jobs_path_v309()
            with self._jobs_lock:
                data = {}
                if os.path.exists(fp):
                    try:
                        raw = json.load(open(fp, "r", encoding="utf-8"))
                        if isinstance(raw, dict): data = raw
                    except Exception: data = {}
                if remove: data.pop(idem_id, None)
                elif isinstance(rec, dict):
                    prev = data.get(idem_id)
                    if isinstance(prev, dict) and prev.get("auto_retried") and (time.time() - float(prev.get("ts") or 0)) < 180.0:
                        rec["auto_retried"] = True
                    data[idem_id] = rec
                    if len(data) > 12:
                        for ok in sorted(data.keys(), key=lambda k: float(data[k].get("ts") or 0))[:-8]: data.pop(ok, None)
                tmp = fp + ".tmp"
                with open(tmp, "w", encoding="utf-8") as f: json.dump(data, f)
                os.replace(tmp, fp)
        except Exception: pass

    def _auto_resume_interrupted_jobs_v309(self, *_):
        try:
            fp = self._resume_jobs_path_v309()
            if not os.path.exists(fp): return
            now, to_run = time.time(), []
            with self._jobs_lock:
                data = json.load(open(fp, "r", encoding="utf-8")) or {}
                if not isinstance(data, dict) or not data: return
                kept = {}
                for k, rec in data.items():
                    if not isinstance(rec, dict): continue
                    if (now - float(rec.get("ts") or 0)) > (24.0 * 3600.0) or rec.get("auto_retried"): continue
                    rec["auto_retried"] = True; rec["ts"] = now
                    kept[k] = rec; to_run.append(rec)
                tmp = fp + ".tmp"
                with open(tmp, "w", encoding="utf-8") as f: json.dump(kept, f)
                os.replace(tmp, fp)
            if to_run:
                show_toast(f"{len(to_run)} interrupted download wahin se resume ho raha hai!")
                for rec in to_run[:3]:
                    self.start_download_bg(
                        rec.get("url", ""), rec.get("kind", "v"), rec.get("fid", "best"),
                        bool(rec.get("needs_merge", False)), rec.get("audio_fid"),
                        rec.get("out_ext", "mp4"), int(rec.get("bitrate") or 0),
                        rec.get("title", "Media"), rec.get("used_client"), from_overlay=True, custom_headers=None,
                    )
        except Exception: pass

    def start_download_bg(self, url, kind, fid, needs_merge, audio_fid, out_ext, bitrate, title, used_client, from_overlay=False, custom_headers=None):
        cancel_ev = threading.Event(); start_gen = 0
        if BRIDGE_READY and ShareBridge is not None:
            try: start_gen = int(ShareBridge.getCancelAllGen())
            except Exception: start_gen = 0
        _idem_key = (str(url or "").strip(), str(kind or ""), str(fid or ""), str(audio_fid or ""), str(out_ext or ""), str(bitrate or ""))
        _dl_now = time.time()
        with self._jobs_lock:
            _imap = getattr(self, "_dl_idem_ts", None)
            if _imap is None:
                _imap = {}; self._dl_idem_ts = _imap
            for _ok_k, _ok_t in list(_imap.items()):
                if (_dl_now - _ok_t) > 10.0: _imap.pop(_ok_k, None)
            _dup = (_dl_now - _imap.get(_idem_key, 0.0)) < 3.0
            if not _dup:
                for _aj in self.active_jobs.values():
                    _cev = _aj.get("cancel_event")
                    if _aj.get("idem_key") == _idem_key and not (_cev is not None and _cev.is_set()):
                        _dup = True; break
            if _dup:
                try: show_toast("Yeh download pehle se chal raha hai!")
                except Exception: pass
                return
            _imap[_idem_key] = _dl_now
            self._job_seq = (self._job_seq % 800) + 1; job_id = self._job_seq
            _r_id_v309 = _hl_v309.sha1("|".join(str(x) for x in _idem_key).encode("utf-8", "ignore")).hexdigest()[:16]
            self.active_jobs[job_id] = {"title": str(title or "Media"), "status": "Starting...", "cancel_event": cancel_ev, "start_gen": start_gen, "idem_key": _idem_key, "resume_id": _r_id_v309}
        _has_ck_hdr = bool(custom_headers and any(str(k).lower() == "cookie" for k in custom_headers.keys()))
        if (not _has_ck_hdr) and str(kind or "") != "batch" and not str(fid or "").startswith(("__batch__|", "__hls__|")):
            self._persist_resume_job_v309(_r_id_v309, {
                "url": str(url or ""), "kind": str(kind or "v"), "fid": str(fid or ""),
                "needs_merge": bool(needs_merge), "audio_fid": audio_fid, "out_ext": str(out_ext or "mp4"),
                "bitrate": int(bitrate or 0), "title": str(title or "Media")[:90],
                "used_client": list(used_client) if isinstance(used_client, (list, tuple)) else None,
                "ts": time.time(), "auto_retried": False,
            })
        if BRIDGE_READY and ShareBridge is not None:
            try: ShareBridge.clearJob(int(job_id))
            except Exception: pass
        self.refresh_multi_dl_ui()
        notify_job_progress(job_id, "Connecting...", str(title)[:45], progress=-1)
        threading.Thread(target=self.download_worker, args=(job_id, cancel_ev, start_gen, url, kind, fid, needs_merge, audio_fid, out_ext, bitrate, title, used_client, from_overlay, custom_headers), daemon=True).start()

    def cleanup_job_files(self, wdir, uid):
        for p in glob.glob(os.path.join(wdir, f"*{uid}*")):
            try: os.remove(p)
            except Exception: pass

    def download_worker(self, job_id, cancel_ev, start_gen, url, kind, fid, needs_merge, audio_fid, out_ext, bitrate, title, used_client, from_overlay=False, custom_headers=None):
        _job_thumb = getattr(self, "_url_thumbs", {}).get(url, "") or getattr(self, "last_thumb", "") or extract_yt_thumb_fallback(url)
        wdir = None; uid = f"j{job_id}_{int(time.time() * 1000)}"; sem_acquired = False; final_ui_msg = None
        def check_cancelled():
            while globals().get("ShareBridge") is not None and ShareBridge.isJobPaused(job_id):
                if self.is_job_cancelled(job_id, cancel_ev, start_gen): raise DownloadCancelled()
                time.sleep(0.35)
            if self.is_job_cancelled(job_id, cancel_ev, start_gen): raise DownloadCancelled()
        def is_cancelled_bool(): return self.is_job_cancelled(job_id, cancel_ev, start_gen)
        def set_job_stage(stage_txt, notif_title, pct=-1):
            with self._jobs_lock:
                if job_id in self.active_jobs: self.active_jobs[job_id]["status"] = stage_txt
            notify_job_progress(job_id, notif_title, str(title)[:45], progress=pct); self.refresh_multi_dl_ui()

        try:
            set_job_stage("Queue...", "Queue mein hai...", -1)
            while not sem_acquired:
                check_cancelled(); sem_acquired = self.dl_semaphore.acquire(timeout=0.5)
            wdir = self.work_dir(); base_name = safe_filename(title); target_ext = out_ext or "mp4"; is_mp3 = (kind == "mp3")
            if kind == "batch" or (isinstance(fid, str) and fid.startswith("__batch__|")):
                import urllib.request
                from concurrent.futures import ThreadPoolExecutor, as_completed
                _bid = str(fid).split("|", 1)[1] if "|" in str(fid) else ""
                _bitems = _BATCH_STORE_V85.get(_bid) or []
                if not _bitems:
                    raise Exception("List expire ho gayi, dubara share karein.")
                _tot_b = len(_bitems)
                _saved_paths = []
                _ts_b = int(time.time())
                set_job_stage(f"Downloading 0/{_tot_b}...", f"Fast Saving {_tot_b} files", 5)
                def _dl_one_b(_bi, _bext, _burl):
                    _bhdrs = {"User-Agent": "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"}
                    if custom_headers: _bhdrs.update(custom_headers)
                    _breq = urllib.request.Request(_burl, headers=_bhdrs)
                    check_cancelled()
                    _bdir = os.path.join("/sdcard/Download/MyTube", "MP3" if _bext in ("mp3", "m4a", "aac", "opus", "wav", "ogg") else ("Photos" if _bext in ("jpg", "jpeg", "png", "webp", "gif") else "Video"))
                    os.makedirs(_bdir, exist_ok=True)
                    _bpath = os.path.join(_bdir, f"{base_name[:35]}_{_ts_b}_{_bi}.{_bext}")
                    with urlopen_media_safe(_breq, timeout=20) as _br, open(_bpath, "wb") as _bf:
                        while True:
                            check_cancelled()
                            _ch = _br.read(65536)
                            if not _ch: break
                            _bf.write(_ch)
                    return _bpath if (os.path.exists(_bpath) and os.path.getsize(_bpath) > 400) else ""
                _done_b = 0
                with ThreadPoolExecutor(max_workers=4) as _ex_b:
                    _futs_b = [_ex_b.submit(_dl_one_b, _bi, _bext, _burl) for _bi, (_bext, _burl) in enumerate(_bitems, 1)]
                    for _fb in as_completed(_futs_b):
                        check_cancelled()
                        _done_b += 1
                        try:
                            _bp = _fb.result()
                            if _bp: _saved_paths.append(_bp)
                        except DownloadCancelled:
                            raise
                        except Exception:
                            pass
                        if _done_b < _tot_b:
                            set_job_stage(f"Downloading {_done_b}/{_tot_b}...", f"Saving {_done_b}/{_tot_b} Photos", int((_done_b * 100) / max(1, _tot_b)))
                if not _saved_paths:
                    raise Exception("Photos save nahi ho paye, dubara try karein.")
                try:
                    _MSC = autoclass("android.media.MediaScannerConnection")
                    if PythonActivity.mActivity: _MSC.scanFile(PythonActivity.mActivity, _saved_paths, None, None)
                except Exception:
                    pass
                _scnt = len(_saved_paths)
                try:
                    with self._jobs_lock:
                        self.active_jobs.pop(job_id, None)
                        _rem_jobs = len(self.active_jobs)
                except Exception:
                    _rem_jobs = 0
                _clear_progress_v89(job_id, _rem_jobs == 0)
                try:
                    Clock.schedule_once(lambda _dt, _j=job_id, _cf=(_rem_jobs == 0): _clear_progress_v89(_j, _cf), 0.45)
                except Exception:
                    pass
                show_toast(f"{_scnt} Photos Gallery/MyTube mein save ho gayi!")
                _post_done_notif_v87(f"{_scnt} Photos Saved!", "Gallery/MyTube mein save ho gaya", (_saved_paths[-1] if _saved_paths else ""))
                return
            if kind == "file" or (isinstance(fid, str) and fid.startswith("__file__|")):
                import urllib.request
                _parts = str(fid).split("|", 2)
                _fext = _parts[1] if len(_parts) >= 3 else "jpg"
                _furl = _parts[2] if len(_parts) >= 3 else url
                set_job_stage("Downloading...", "Downloading...", 10)
                _hdrs = {"User-Agent": "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36"}
                if custom_headers: _hdrs.update(custom_headers)
                _req = urllib.request.Request(_furl, headers=_hdrs)
                _out_dir = os.path.join("/sdcard/Download/MyTube", "PDF" if _fext == "pdf" else ("MP3" if _fext in ("mp3", "m4a", "aac", "opus", "wav", "ogg") else ("Photos" if _fext in ("jpg", "jpeg", "png", "webp", "gif") else ("Files" if _fext in ("zip", "rar", "7z", "apk", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "epub", "tar", "gz", "bin") else "Video"))))
                os.makedirs(_out_dir, exist_ok=True)
                _fname = f"{(_strip_media_ext_v32(base_name))[:50]}_{int(time.time())}.{_fext}"
                _out_path = os.path.join(_out_dir, _fname)
                _last_t = 0.0
                def _on_direct_prog(_g, _t, _spd):
                    _sp_s = _fmt_speed_v26(_spd)
                    _pct = int((_g * 100) / _t) if _t > 0 else -1
                    _lbl = (f"Turbo {_pct}%" if _pct >= 0 else "Downloading...") + (f" · {_sp_s}" if _sp_s else "")
                    set_job_stage(_lbl, _lbl, _pct)
                _turbo_ok_f = _turbo_range_dl_v26(_furl, _hdrs, _out_path, check_ctrl=check_cancelled, on_prog=_on_direct_prog, max_conns=16, reject_html=(_fext not in ("html", "htm")), resume_key=f"direct|{_furl}|{_fext}")
                if not _turbo_ok_f:
                    with urlopen_media_safe(_req, timeout=25) as _resp, open(_out_path, "wb") as _fp:
                        _ct_f = str(_resp.headers.get('Content-Type') or '').lower()
                        if _ct_f.startswith('text/html') and _fext not in ('html', 'htm'):
                            try: _fp.close(); os.remove(_out_path)
                            except Exception: pass
                            raise RuntimeError('Direct file nahi mili — Browser mein play ya login karke Download dabao')
                        _tot = int(_resp.headers.get("Content-Length") or 0)
                        _got = 0
                        while True:
                            check_cancelled()
                            _ch = _resp.read(262144)
                            if not _ch: break
                            _fp.write(_ch); _got += len(_ch)
                            _now = time.monotonic()
                            if (_now - _last_t) >= 0.4:
                                _last_t = _now
                                _pct = int((_got * 100) / _tot) if _tot > 0 else -1
                                _lbl = f"Downloading {_pct}%" if _pct >= 0 else "Downloading..."
                                set_job_stage(_lbl, _lbl, _pct)
                try:
                    _MSC = autoclass("android.media.MediaScannerConnection")
                    _PA = autoclass("org.kivy.android.PythonActivity")
                    _MSC.scanFile(_PA.mActivity, [_out_path], None, None)
                except Exception: pass
                try:
                    _PA2 = autoclass('org.kivy.android.PythonActivity').mActivity
                    _Svc = autoclass('com.clipflowapps.clipflowsaver.DownloadKeepAliveService')
                    _Svc.cancelJobNotif(_PA2, job_id)
                except Exception: pass
                show_toast("Download complete!")
                try:
                    with self._jobs_lock:
                        self.active_jobs.pop(job_id, None)
                        _rem_f = len(self.active_jobs)
                except Exception:
                    _rem_f = 0
                try:
                    cancel_job_notif(job_id)
                except Exception:
                    pass
                if _rem_f == 0:
                    try:
                        stop_fg_download_service()
                    except Exception:
                        pass
                try:
                    with self._jobs_lock:
                        self.active_jobs.pop(job_id, None)
                        _rem_f = len(self.active_jobs)
                except Exception:
                    _rem_f = 0
                _clear_progress_v89(job_id, _rem_f == 0)
                try:
                    Clock.schedule_once(lambda _dt, _j=job_id, _cf=(_rem_f == 0): _clear_progress_v89(_j, _cf), 0.45)
                except Exception:
                    pass
                _rid_d = (self.active_jobs.get(job_id) or {}).get("resume_id") or _hl_v309.sha1("|".join(str(x) for x in (str(url or "").strip(), str(kind or ""), str(fid or ""), str(audio_fid or ""), str(out_ext or ""), str(bitrate or ""))).encode("utf-8", "ignore")).hexdigest()[:16]
                self._persist_resume_job_v309(_rid_d, remove=True)
                _post_done_notif_v87("Download Complete!", f"{_fname} MyTube folder mein save ho gaya", _out_path)
                return
            ff_log = os.path.join(wdir, f"ff_{uid}.log"); last_notify_t = [0.0]

            def emit_progress(stage_label, dl, total, spd=0):
                now = time.monotonic()
                if now - last_notify_t[0] < 0.5: return
                last_notify_t[0] = now
                sp_s = f" · {spd / 1048576.0:.1f} MB/s" if spd >= 1048576 else (f" · {spd / 1024.0:.0f} KB/s" if spd > 0 else "")
                if total > 0: pct = min(99, int(dl * 100 / total)); set_job_stage(f"{pct}%{sp_s}", f"{stage_label} {pct}%{sp_s}", pct)
                else: mb = dl / (1024.0 * 1024.0); set_job_stage(f"{mb:.1f} MB{sp_s}", f"{stage_label} ({mb:.1f} MB){sp_s}", -1)

            def make_hook(stage_label):
                def hook(d):
                    check_cancelled()
                    check_cancelled()
                    if d["status"] == "downloading":
                        emit_progress(stage_label, d.get("downloaded_bytes") or 0, d.get("total_bytes") or d.get("total_bytes_estimate") or 0, d.get("speed") or 0)
                return hook

            common_opts = {
                "quiet": True,
                "no_warnings": True,
                "nocheckcertificate": True,
                "cachedir": False,
                "noplaylist": True,
                "socket_timeout": 20,
                "retries": 5,
                "fragment_retries": 5,
                "concurrent_fragment_downloads": 12,
                "http_chunk_size": 10485760,
                "buffersize": 1048576,
                "logger": SilentLogger(),
            }
            if custom_headers:
                common_opts["http_headers"] = dict(custom_headers)
            _norm_used_client = used_client if (isinstance(used_client, (list, tuple)) and len(used_client) > 0) else None
            if _norm_used_client is not None:
                common_opts["extractor_args"] = {"youtube": {"player_client": list(_norm_used_client)}}

            _is_yt_dl = ("youtube.com" in str(url or "").lower() or "youtu.be" in str(url or "").lower())

            def _ytdl_dl_safe(fmt_str, out_prefix, stage_lbl, fallback_fmt=None, on_prog_override=None, cancel_extra=None, max_conns_override=None):
                def _chk_c_v308():
                    check_cancelled()
                    if cancel_extra is not None and cancel_extra.is_set():
                        raise DownloadCancelled()
                def _prog_v308(g, t, spd, _lbl=stage_lbl):
                    if on_prog_override is not None:
                        on_prog_override(g, t, spd)
                    else:
                        emit_progress(_lbl, g, t, spd)
                def _hook_v308(d):
                    _chk_c_v308()
                    if d["status"] == "downloading":
                        _prog_v308(d.get("downloaded_bytes") or 0, d.get("total_bytes") or d.get("total_bytes_estimate") or 0, d.get("speed") or 0, stage_lbl)
                _mc_ny = int(max_conns_override) if max_conns_override else 16
                _mc_yt = int(max_conns_override) if max_conns_override else 12
                if not _is_yt_dl:
                    _opts = {**common_opts, "format": fmt_str, "outtmpl": out_prefix + ".%(ext)s", "progress_hooks": [_hook_v308]}
                    _tf_ny, _ = _ytdl_turbo_single_v26(yt_dlp, _opts, url, out_prefix, check_ctrl=_chk_c_v308, on_prog=lambda g, t, spd: _prog_v308(g, t, spd, f"Turbo {stage_lbl}"), max_conns=_mc_ny, resume_key=f"ny|{url}|{fmt_str}")
                    if not _tf_ny:
                        with yt_dlp.YoutubeDL(_opts) as ydl:
                            ydl.download([url])
                    return

                _raw_plan = [
                    (_norm_used_client, False, fmt_str),
                    (["android_sdkless"], True, fmt_str),
                ]
                if fallback_fmt:
                    _raw_plan.extend([
                        (["android_sdkless"], True, fallback_fmt),
                        (["ios", "mweb"], True, fallback_fmt),
                        (["web"], True, fallback_fmt),
                        (None, True, fallback_fmt),
                    ])
                else:
                    _raw_plan.extend([
                        (["ios", "mweb"], True, fmt_str),
                        (["web"], True, fmt_str),
                    ])

                _plan = []
                _seen_p = set()
                for _pc, _drop_h, _fs in _raw_plan:
                    _k = (tuple(_pc) if _pc else None, bool(_drop_h), str(_fs))
                    if _k not in _seen_p:
                        _seen_p.add(_k)
                        _plan.append((_pc, _drop_h, _fs))

                _last_ex = None
                for _idx, (_pc, _drop_h, _fs) in enumerate(_plan):
                    _chk_c_v308()
                    for _old_p in glob.glob(out_prefix + ".*"):
                        try:
                            os.remove(_old_p)
                        except Exception:
                            pass
                    _opts = dict(common_opts)
                    _opts["format"] = _fs
                    _opts["outtmpl"] = out_prefix + ".%(ext)s"
                    _opts["progress_hooks"] = [_hook_v308]
                    _opts["cachedir"] = False
                    if _drop_h:
                        _opts.pop("http_headers", None)
                    if _pc is not None:
                        _opts["extractor_args"] = {"youtube": {"player_client": list(_pc)}}
                    else:
                        _opts.pop("extractor_args", None)
                    if _idx < len(_plan) - 1:
                        _opts["retries"] = 2
                        _opts["fragment_retries"] = 2
                    try:
                        _tf_yt, _ = _ytdl_turbo_single_v26(yt_dlp, _opts, url, out_prefix, check_ctrl=_chk_c_v308, on_prog=lambda g, t, spd: _prog_v308(g, t, spd, f"Turbo {stage_lbl}"), max_conns=_mc_yt, resume_key=f"yt|{url}|{fmt_str}")
                        if not _tf_yt:
                            with yt_dlp.YoutubeDL(_opts) as ydl:
                                ydl.download([url])
                        _got_f = [p for p in glob.glob(out_prefix + ".*") if not p.endswith(".part")]
                        if _got_f:
                            return
                        _last_ex = RuntimeError("Download output empty")
                    except DownloadCancelled:
                        raise
                    except Exception as _ex:
                        _last_ex = _ex
                        _el = str(_ex).lower()
                        _retryable = any(t in _el for t in (
                            "403", "forbidden", "requested format", "not available",
                            "sign in", "bot", "http error 4", "unable to download video data",
                            "urlopen error", "connection reset", "timed out",
                        ))
                        if not _retryable:
                            raise
                        if _idx < len(_plan) - 1:
                            time.sleep(0.4)
                            set_job_stage("Retry...", f"{stage_lbl} (retry {_idx + 1})", -1)
                if _last_ex is not None:
                    raise _last_ex
                raise RuntimeError("Download failed after client retries")
            check_cancelled(); local_out = os.path.join(wdir, f"out_{uid}.{target_ext}")

            if isinstance(fid, str) and fid.startswith("__hls__|"):
                _hls_u = str(fid).split("|", 1)[1]
                final_filename = f"{base_name}.mp4"
                local_out = os.path.join(wdir, f"out_{uid}.mp4")
                raw_prefix = os.path.join(wdir, f"hls_{uid}")
                set_job_stage("Stream...", "Stream Download...", -1)
                _h_opts = {
                    **common_opts,
                    "format": "best",
                    "outtmpl": raw_prefix + ".%(ext)s",
                    "progress_hooks": [make_hook("Stream Download")],
                }
                _h_err = None
                try:
                    with yt_dlp.YoutubeDL(_h_opts) as _hydl:
                        _hydl.download([_hls_u])
                except DownloadCancelled:
                    raise
                except Exception as _he:
                    _h_err = _he
                _h_files = [p for p in glob.glob(raw_prefix + ".*") if not p.endswith(".part")]
                if _h_files:
                    _hf = _h_files[0]
                    set_job_stage("Finalizing...", "Finalizing MP4...", 96)
                    _ok_h, _ = run_ffmpeg_cmd(["-y", "-i", _hf, "-c", "copy", "-bsf:a", "aac_adtstoasc", "-movflags", "+faststart", local_out], is_cancelled_bool, ff_log)
                    if (not _ok_h) or (not os.path.exists(local_out)) or os.path.getsize(local_out) < 1000:
                        _ok_h, _ = run_ffmpeg_cmd(["-y", "-i", _hf, "-c", "copy", "-movflags", "+faststart", local_out], is_cancelled_bool, ff_log)
                    if _ok_h and os.path.exists(local_out) and os.path.getsize(local_out) >= 1000:
                        try: os.remove(_hf)
                        except Exception: pass
                    else:
                        os.replace(_hf, local_out)
                else:
                    _hdr_lines = "".join(f"{hk}: {hv}\r\n" for hk, hv in (custom_headers or {}).items() if hk and hv)
                    _ff_h = ["-y"]
                    if _hdr_lines:
                        _ff_h += ["-headers", _hdr_lines]
                    _ff_h += ["-i", _hls_u, "-c", "copy", "-bsf:a", "aac_adtstoasc", "-movflags", "+faststart", local_out]
                    _ok_h2, _err_h2 = run_ffmpeg_cmd(_ff_h, is_cancelled_bool, ff_log)
                    if (not _ok_h2) or (not os.path.exists(local_out)) or os.path.getsize(local_out) < 1000:
                        raise RuntimeError(f"Stream fail: {_h_err or _err_h2}")
            elif is_mp3:
                src_prefix = os.path.join(wdir, f"a_{uid}"); set_job_stage("Audio...", "Audio Download...", -1)
                if fid == "__direct__":
                    src_audio = os.path.join(wdir, f"a_{uid}.bin")
                    try: download_direct_http(url, src_audio, custom_headers, check_cancelled, lambda dl, tot: emit_progress("Audio Download", dl, tot))
                    except DownloadCancelled: raise
                    except Exception:
                        _ytdl_dl_safe("bestaudio/best", src_prefix, "Audio Download", fallback_fmt="bestaudio[format_note*=original][ext=m4a]/bestaudio[ext=m4a]/140/bestaudio/best")
                        dl_f = [p for p in glob.glob(src_prefix + ".*") if not p.endswith(".part")]
                        if not dl_f: raise RuntimeError("Audio download nahi hua")
                        src_audio = dl_f[0]
                else:
                    _ytdl_dl_safe(fid, src_prefix, "Audio Download", fallback_fmt="bestaudio[format_note*=original][ext=m4a]/bestaudio[ext=m4a]/140/bestaudio/best")
                    dl_f = [p for p in glob.glob(src_prefix + ".*") if not p.endswith(".part")]
                    if not dl_f: raise RuntimeError("Audio file download nahi hui")
                    src_audio = dl_f[0]
                check_cancelled(); final_filename = f"{base_name}_{bitrate}k.mp3"; local_out = os.path.join(wdir, f"out_{uid}.mp3")
                set_job_stage(f"MP3 {bitrate}k...", f"Converting MP3 {bitrate}k...", -1)
                ok, err = run_ffmpeg_cmd(["-y", "-threads", "0", "-i", src_audio, "-vn", "-c:a", "libmp3lame", "-compression_level", "9", "-b:a", f"{bitrate}k", "-id3v2_version", "3", local_out], is_cancelled_bool, ff_log)
                if not ok or not os.path.exists(local_out) or os.path.getsize(local_out) < 1000:
                    ok, err = run_ffmpeg_cmd(["-y", "-threads", "0", "-i", src_audio, "-vn", "-compression_level", "9", "-b:a", f"{bitrate}k", local_out], is_cancelled_bool, ff_log)
                if ok and os.path.exists(local_out) and os.path.getsize(local_out) >= 1000:
                    try: os.remove(src_audio)
                    except Exception: pass
                else: raise RuntimeError(f"MP3 convert failed: {err}")

            elif needs_merge and audio_fid:
                final_filename = f"{_strip_media_ext_v32(base_name)}.{target_ext}"
                v_prefix = os.path.join(wdir, f"v_{uid}"); a_prefix = os.path.join(wdir, f"a_{uid}")
                set_job_stage("Turbo HD...", "Turbo Video + Audio...", -1)
                _fb_done = False
                try:
                    _par_abort_v308 = threading.Event()
                    _par_lock_v308 = threading.Lock()
                    _par_st_v308 = {"v": [0, 0, 0.0], "a": [0, 0, 0.0]}
                    def _emit_par_v308():
                        with _par_lock_v308:
                            _vg, _vt, _vs = _par_st_v308["v"]
                            _ag, _at, _as = _par_st_v308["a"]
                        _got_p = _vg + _ag
                        _spd_p = _vs + _as
                        if _vt > 0:
                            _tot_p = _vt + max(_at, _ag)
                            emit_progress("Turbo HD", min(_tot_p, _got_p), _tot_p, _spd_p)
                        else:
                            emit_progress("Turbo HD", _got_p, 0, _spd_p)
                    def _prog_v_v308(g, t, spd):
                        with _par_lock_v308: _par_st_v308["v"] = [int(g or 0), int(t or 0), float(spd or 0.0)]
                        _emit_par_v308()
                    def _prog_a_v308(g, t, spd):
                        with _par_lock_v308: _par_st_v308["a"] = [int(g or 0), int(t or 0), float(spd or 0.0)]
                        _emit_par_v308()
                    _par_errs = []
                    def _run_par_stream(_kind_p, _fmt_p, _pref_p, _lbl_p, _fb_p, _cb_p, _mc_p):
                        try:
                            _ytdl_dl_safe(_fmt_p, _pref_p, _lbl_p, fallback_fmt=_fb_p, on_prog_override=_cb_p, cancel_extra=_par_abort_v308, max_conns_override=_mc_p)
                        except Exception as _pex:
                            _par_abort_v308.set()
                            with _par_lock_v308:
                                _par_errs.append((_kind_p, _pex))
                    with _cf_v26.ThreadPoolExecutor(max_workers=2) as _par_ex:
                        _fv = _par_ex.submit(_run_par_stream, "v", fid, v_prefix, "Video Download", "bestvideo[ext=mp4]/bestvideo/best", _prog_v_v308, 10)
                        _fa = _par_ex.submit(_run_par_stream, "a", audio_fid, a_prefix, "Audio Download", "bestaudio[format_note*=original][ext=m4a]/bestaudio[ext=m4a]/140/bestaudio/best", _prog_a_v308, 4)
                        _fv.result(); _fa.result()
                    check_cancelled()
                    if _par_errs:
                        _real_err = next((_e for _, _e in _par_errs if not isinstance(_e, DownloadCancelled)), _par_errs[0][1])
                        raise _real_err
                except DownloadCancelled:
                    raise
                except Exception as _vm_ex:
                    if not _is_yt_dl:
                        raise
                    _vel = str(_vm_ex).lower()
                    if not any(t in _vel for t in ("403", "forbidden", "requested format", "not available", "unable to download video data")):
                        raise
                    _fb_prefix = os.path.join(wdir, f"fb_{uid}")
                    set_job_stage("Fallback...", "Progressive Fallback...", -1)
                    _ytdl_dl_safe("18/best[ext=mp4]/best", _fb_prefix, "Video Download", fallback_fmt="best")
                    _fb_files = [p for p in glob.glob(_fb_prefix + ".*") if not p.endswith(".part")]
                    if not _fb_files:
                        raise _vm_ex
                    _fb_ext = os.path.splitext(_fb_files[0])[1].lstrip(".").lower() or target_ext
                    final_filename = f"{_strip_media_ext_v32(base_name)}.{_fb_ext}"
                    local_out = os.path.join(wdir, f"out_{uid}.{_fb_ext}")
                    os.replace(_fb_files[0], local_out)
                    _fb_done = True
                if not _fb_done:
                    check_cancelled()
                    v_files = [p for p in glob.glob(v_prefix + ".*") if not p.endswith(".part")]
                    a_files = [p for p in glob.glob(a_prefix + ".*") if not p.endswith(".part")]
                    if not v_files or not a_files: raise RuntimeError("Video/Audio temp files missing")
                    v_tmp, a_tmp = v_files[0], a_files[0]; set_job_stage("Merging...", "Merging Video + Audio...", -1)
                    try:
                        _dw_in_sz = (os.path.getsize(v_tmp) if os.path.exists(v_tmp) else 0) + (os.path.getsize(a_tmp) if os.path.exists(a_tmp) else 0)
                    except Exception:
                        _dw_in_sz = 0
                    _dw_fs = ["-movflags", "+faststart"] if (target_ext == "mp4" and _dw_in_sz <= (250 * 1024 * 1024)) else []
                    def _dw_ok_out(p):
                        if (not os.path.exists(p)) or os.path.getsize(p) < 1000:
                            return False
                        return _mp4_has_moov_atom(p) if target_ext == "mp4" else True
                    cmd1 = ["-y", "-i", v_tmp, "-i", a_tmp, "-map", "0:v:0", "-map", "1:a:0", "-c", "copy", "-shortest"] + _dw_fs + [local_out]
                    ok, err = run_ffmpeg_cmd(cmd1, is_cancelled_bool, ff_log)
                    if (not ok) or (not _dw_ok_out(local_out)):
                        if target_ext == "mp4":
                            try:
                                if os.path.exists(local_out): os.remove(local_out)
                            except Exception: pass
                            ok, err = run_ffmpeg_cmd(["-y", "-i", v_tmp, "-i", a_tmp, "-map", "0:v:0", "-map", "1:a:0", "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-shortest"] + _dw_fs + [local_out], is_cancelled_bool, ff_log)
                    if (not ok) or (not _dw_ok_out(local_out)):
                        if not merge_video_audio_fallback(v_tmp, a_tmp, local_out, is_cancelled_bool, is_webm=(target_ext == "webm")):
                            raise RuntimeError(f"Audio merge failed: {err}")
                    for p in (v_tmp, a_tmp):
                        try: os.remove(p)
                        except Exception: pass
            else:
                final_filename = f"{_strip_media_ext_v32(base_name)}.{target_ext}"; set_job_stage("Downloading...", "Downloading...", -1)
                if fid == "__direct__":
                    try: download_direct_http(url, local_out, custom_headers, check_cancelled, lambda dl, tot: emit_progress("Downloading", dl, tot))
                    except DownloadCancelled: raise
                    except Exception:
                        raw_prefix = os.path.join(wdir, f"raw_{uid}")
                        _ytdl_dl_safe("best", raw_prefix, "Downloading", fallback_fmt="18/best[ext=mp4]/best")
                        raw_files = [p for p in glob.glob(raw_prefix + ".*") if not p.endswith(".part")]
                        if not raw_files: raise RuntimeError("Video file download nahi hui")
                        os.replace(raw_files[0], local_out)
                else:
                    raw_prefix = os.path.join(wdir, f"raw_{uid}")
                    _ytdl_dl_safe(fid, raw_prefix, "Downloading", fallback_fmt="18/best[ext=mp4]/best")
                    check_cancelled()
                    raw_files = [p for p in glob.glob(raw_prefix + ".*") if not p.endswith(".part")]
                    if not raw_files: raise RuntimeError("Video file download nahi hui")
                    raw_file = raw_files[0]
                    if (target_ext == "mp4") and (".m3u8" in url.lower() or raw_file.lower().endswith(".ts")):
                        set_job_stage("Finalizing...", "Finalizing MP4...", 96)
                        ok, _ = run_ffmpeg_cmd(["-y", "-i", raw_file, "-c", "copy", "-bsf:a", "aac_adtstoasc", "-movflags", "+faststart", local_out], is_cancelled_bool, ff_log)
                        if (not ok) or (not os.path.exists(local_out)) or os.path.getsize(local_out) < 1000:
                            ok, _ = run_ffmpeg_cmd(["-y", "-i", raw_file, "-c", "copy", "-movflags", "+faststart", local_out], is_cancelled_bool, ff_log)
                        if ok and os.path.exists(local_out) and os.path.getsize(local_out) >= 1000:
                            try: os.remove(raw_file)
                            except Exception: pass
                        else: os.replace(raw_file, local_out)
                    else: os.replace(raw_file, local_out)

            check_cancelled(); set_job_stage("Saving...", "Saving to Downloads...", 99)
            if is_mp3:
                try: embed_mp3_cover(local_out, _job_thumb)
                except Exception: pass
            saved_path, media_uri, media_mime = save_to_public_downloads(local_out, final_filename, is_audio=is_mp3)
            saved_path = auto_sort_mytube_file(saved_path, kind, _job_thumb, url, embed_art=False)
            show_done_notification("MP3 Ready! Tap to Play" if is_mp3 else "Video Ready! Tap to Play", final_filename[:55], media_uri, media_mime, 2000 + job_id)
            cancel_job_notif(job_id)
            if from_overlay: show_toast("Download complete!")
            else: Clock.schedule_once(lambda *_, sp=saved_path, mu=media_uri, mm=media_mime: self.show_complete_popup(sp, mu, mm), 0)
            _rid_ok = (self.active_jobs.get(job_id) or {}).get("resume_id")
            if _rid_ok: self._persist_resume_job_v309(_rid_ok, remove=True)
            final_ui_msg = "Ready! Link paste karo, Share karo, ya Google Browser kholo."
        except DownloadCancelled:
            _rid_cn = (self.active_jobs.get(job_id) or {}).get("resume_id")
            if _rid_cn: self._persist_resume_job_v309(_rid_cn, remove=True)
            if wdir: self.cleanup_job_files(wdir, uid)
            cancel_job_notif(job_id); show_toast(f"Stopped: {str(title)[:28]}"); final_ui_msg = "Download stop kar diya gaya."
        except Exception as e:
            err = ('Instagram post load nahi ho payi, Dubara Try karein.' if 'IG_FAST_PATH_V87' in str(e) else str(e))[:150]
            if wdir: self.cleanup_job_files(wdir, uid)
            cancel_job_notif(job_id); show_done_notification("Download Failed", f"{str(title)[:24]}: {err}", "", "", 3000 + job_id)
            show_toast(f"Failed: {err[:50]}"); final_ui_msg = f"Download Failed: {err}"
        finally:
            if sem_acquired:
                try: self.dl_semaphore.release()
                except Exception: pass
            with self._jobs_lock: self.active_jobs.pop(job_id, None); remaining = len(self.active_jobs)
            if BRIDGE_READY and ShareBridge is not None:
                try: ShareBridge.clearJob(int(job_id))
                except Exception: pass
            if remaining == 0: stop_fg_download_service()
            self.refresh_multi_dl_ui(fallback_msg=final_ui_msg); self.save_app_state()


if __name__ == "__main__":
    MyTubeApp().run()
