# Leica Essential Cloud & Essential Moment — Media Editor Static Analysis

Static analysis of two `com.miui.mediaeditor` APKs:
- **Xiaomi 17 Ultra (`nezha`)**: `17U-MediaEditor.apk` — version `2.10.43.0.6` (`versionCode 210994306`)
- **Xiaomi 18 Pro (`hongkong`)**: `MiMediaEditor.apk` — version `2.10.40.7` (`versionCode 210994070`)

Both builds contain **both** cloud edit interfaces with identical layout files and identical gating logic; only obfuscated class/field names differ between builds.

---

## 1. Where Both Cloud Edit Interfaces Live

Both interfaces share a single entry Activity, `com.miui.mediaeditor.legendary.LegendaryActivity`, which switches theme, UI fragment, dialogs, notifications, and recent-tasks tab based on the enum `com.miui.mediaeditor.legendary.h` (`h$a.a()`):

| Component | **Leica Essential** (`h.LEICA`, ordinal `0`) | **Essential Moment** (`h.XM_LEGEND`, ordinal `1`) |
|---|---|---|
| **Activity** | `com.miui.mediaeditor.legendary.LegendaryActivity` | `com.miui.mediaeditor.legendary.LegendaryActivity` (`R.style.LegendaryTheme_Mi`) |
| **UI Fragment (17U / 18P)** | `xv.o` / `zv.m` | `xv.t` / `zv.r` |
| **Layout XML** | `res/layout/activity_legendary.xml` (15,831 B) | `res/layout/activity_legendary_mi.xml` (17,071 B — `FloatingImageView`, `GradientProgressBar`, AI-Points bar) |
| **Info / Guide Dialog** | `R.string.legendary_info_title` (`LegendaryBottomDialogParams`, `legendary_bottom_guide_dialog.xml`) | `R.string.legendary_mi_info_title` (`BottomDialogParams`, `legendary_mi_bottom_guide_dialog.xml`) |
| **Recent Tasks Tab (17U / 18P)** | `s50.i.LEGENDARY` / `u50.j.LEGENDARY` | `s50.i.LEGENDARY_MI` / `u50.j.LEGENDARY_MI` |
| **Recent Tasks Init (17U / 18P)** | `fw.d.a()` -> `s50.j.a(LEGENDARY, new fw.b(0))` | `fw.d.a()` -> `s50.j.a(LEGENDARY_MI, new fw.b(0))` (`hw.d.a()` / `c90.d(1)` in 18P) |
| **Gallery Capability Key** | `"method_is_legend_available"` | `"method_is_xm_legend_available"` |
| **Cloud API** | `LegendCloudManager` (`pn.a`: `/aiPhotoCloud/api/legendV2/create`, `getResult`, `list`) | Same endpoints + `checkXmLegendCloudEntryIfNeeded` (CTA + login + `AiPointsRepository`) |

---

## 2. Flags That Enable Each Mode

### 2.1 System Properties & `Build` Flags

| Flag / Property | **Leica Essential** (`LEICA`) | **Essential Moment** (`XM_LEGEND`) | Checked In (17U / 18P) |
|---|---|---|---|
| `Build.DEVICE` (`ro.product.device`) | `"nezha"` | `"madrid"`, `"hongkong"`, or `"nezha"` | `rt.a.g()` / `ft.s.f24806a` (17U), `ft.t.f26793a` (18P) |
| `ro.theme_customize` | **`"LCC"`** | **Anything other than `"LCC"`** (when `nezha`) | `rt.a.g()` (XOR-decoded with `0xBC58` in 17U) |
| `ro.miui.build.region` | **`"cn"`** (case-insensitive) | **`"cn"`** (case-insensitive) | `ah0.b.g()` (17U) / `iz0.d.a()` (18P) |

### 2.2 Gallery ↔ MediaEditor Capability Flags (`MediaEditorProviderForGallery`)

`com.miui.gallery` queries `com.miui.mediaeditor.provider.MediaEditorProviderForGallery.call(String, String, Bundle)` both individually and via the bulk `getGalleryDeviceCapabilities` `Bundle`:

| Capability Key | Condition (17U / 18P) | Enables |
|---|---|---|
| `"method_is_legend_available"` (`"key_common_is_available"`) | `rt.a.g() && ah0.b.g()` / `rt.a.g() && iz0.d.a()` | **Leica Essential Cloud** |
| `"method_is_xm_legend_available"` (`"key_common_is_available"`) | `ft.s.a()` / `ft.t.a()` | **Essential Moment Cloud** |

### 2.3 Internal Code & UI Mode Flags

| Internal Flag / Method | 17U (`2.10.43.0.6`) | 18P (`2.10.40.7`) | Behavior |
|---|---|---|---|
| `isLeicaNezha()` | `rt.a.g()` | `rt.a.g()` | `true` on `nezha` + `ro.theme_customize == "LCC"`; also sets `deviceType = 1` in `CreateLegendV2TaskParams` and `PreCheckBillingProcessParam` |
| `isCnRegion()` | `ah0.b.g()` | `iz0.d.a()` | `ro.miui.build.region.equalsIgnoreCase("cn")` |
| `isXmLegendAvailable()` | `ft.s.a()` | `ft.t.a()` | `{"madrid", "hongkong", "nezha"}.contains(Build.DEVICE) && !rt.a.g() && isCnRegion()` |
| UI mode resolver | `com.miui.mediaeditor.legendary.h$a.a()` | `com.miui.mediaeditor.legendary.h$a.a()` | `isXmLegendAvailable() ? h.XM_LEGEND : h.LEICA` |
| `isCloudRender()` | `com.miui.mediaeditor.legendary.j.j0()` | `com.miui.mediaeditor.legendary.j.j0()` | `true` for `M9`, `M10R`, `TELEPHOTO_CLOUD`, and `M3` V2+bokeh; `false` for local `M3` (V1 or non-bokeh) |

### 2.4 Matrix on Xiaomi 17 Ultra (`nezha`)

| 17 Ultra Variant | `method_is_legend_available` | `method_is_xm_legend_available` | Active UI in `LegendaryActivity` |
|---|---|---|---|
| **CN ROM, standard** (non-`LCC`) | `false` | **`true`** | Essential Moment (`XM_LEGEND`) |
| **CN ROM, Leica Edition** (`LCC`) | **`true`** | `false` | Leica Essential (`LEICA`) |
| **Global / EEA ROM** (any) | `false` | `false` | Hidden by Gallery |

---

## 3. Photo EXIF / MakerNote Flags (Per-Photo Mode Detection)

Read by `LegendaryVersionResolver` (`lv.j0` in 17U / `lv.t0` in 18P):

| Tag / Key | Location | Values | Mode Enabled |
|---|---|---|---|
| `MomentVersion` | MakerNote (V2) | `>= 2` | Required for V2 detection (takes priority over V1) |
| `MomentSubMode` | MakerNote (V2) | `1` = `M9`, `2` = `M3`, `3` = `M10R` | Selects `Legend.M9`, `Legend.MONOPAN`, or `Legend.M10R` |
| `MomentType` / `MomentPro` | MakerNote (V2) | logged/parsed alongside `MomentVersion` | V2 metadata |
| `depthMapVersion` | EXIF | `>= 4` | Enables `_BOKEH` variant (`M3_BOKEH`, `M9_BOKEH`, `M10R_BOKEH`) |
| `legendmode` (`0x88B0`) | EXIF (V1 fallback) | byte `1` = `M9`, `2` = `M3` | V1 fallback only (**cannot** trigger `M10R`) |
| Legend info string | Intent / info | `"Legend.zoom"` or `"Default.zoom"` | Enables `TELEPHOTO_CLOUD` (`Legend.TELEPHOTO_CLOUD`) |

---

## 4. How `HyperLegendCloud` Activates It Without Global Side Effects

Instead of spoofing `ro.miui.build.region` or `rt.a.g()` globally (which affects ~30 unrelated CN-only watermarks/AI features), `HyperLegendCloud` hooks only the 4 legendary-specific surfaces inside `com.miui.mediaeditor`:

1. `MediaEditorProviderForGallery.call(String, String, Bundle)` (unobfuscated) — overrides `method_is_legend_available` and `method_is_xm_legend_available`.
2. `com.miui.mediaeditor.legendary.h$a.a()` — selects `h.XM_LEGEND` or `h.LEICA`.
3. `ft.s.a()` (17U) / `ft.t.a()` (18P) — structurally matched via the `{"madrid", "hongkong", "nezha"}` set.
4. `fw.d.a()` (17U) / `hw.d.a()` (18P) — registers the `LEGENDARY` recent-tasks tab when `LEICA` mode is active on non-`LCC` or Global ROMs.

Account login, CTA, and server-side billing/quota checks (`AiPointsRepository`) are left untouched.
