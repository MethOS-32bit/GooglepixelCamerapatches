# Google Pixel Camera Patches

[Morphe](https://github.com/MorpheApp) patches for Google Pixel Camera (`com.google.android.GoogleCamera`).
They add features to the camera: more quick access controls with saved positions and a Bluetooth
remote, focus tools (a focus magnifier, manual focus in video, focus presets), two extra cameras
(Burst and AutoSnap), a name and date stamp on photos, saving photos straight to a USB drive,
SD card or cloud folder, opening photos in the gallery app of your choice, offline voice control, and a
fix for zoom buttons that ignore taps. The bundle also includes 13 patches ported from
[Akshayykadam/Pixel-Camera](#patches-ported-from-akshayykadampixel-camera), such as Camera Looks and
10-bit video.

It also has patches for **Google Photos**: the 16 patches of
[MGP Patch](#google-photos-patches-from-mgp-patch) by Akash Sriram (GmsCore support, AMOLED dark
theme, DCIM and backup folder control and more) and a patch that
[removes the 200-item share limit](#google-photos-remove-share-limit).

## Contents

- [Getting started](#getting-started)
- [All patches at a glance](#all-patches-at-a-glance)
- [Where the settings are](#where-the-settings-are)
- Quick access controls: [Three quick access controls per side](#three-quick-access-controls-per-side),
  [Quick access save and erase buttons](#quick-access-save-and-erase-buttons),
  [Bluetooth remote for quick access controls](#bluetooth-remote-for-quick-access-controls)
- Zoom: [Zoom buttons work in every mode](#zoom-buttons-work-in-every-mode),
  [Focal length cycling](#focal-length-cycling)
- Focus: [Focus magnifier](#focus-magnifier), [Manual focus in video](#manual-focus-in-video),
  [Focus distance readout](#focus-distance-readout),
  [Focus options in all photo modes](#focus-options-in-all-photo-modes),
  [Replace Camera Coach with focus button](#replace-camera-coach-with-focus-button)
- [Voice control](#voice-control)
- Extra cameras: [Burst camera](#burst-camera), [AutoSnap](#autosnap)
- Photos: [Photo stamp](#photo-stamp), [Save photos to a folder](#save-photos-to-a-folder),
  [Choose the gallery app](#choose-the-gallery-app)
- [Debug log](#debug-log)
- [Google Photos patches (from MGP Patch)](#google-photos-patches-from-mgp-patch)
- [Google Photos: Remove share limit](#google-photos-remove-share-limit)
- [Google Photos: Select all in albums](#google-photos-select-all-in-albums)
- [How the patches work together](#how-the-patches-work-together)
- [Troubleshooting](#troubleshooting)
- [Patches ported from Akshayykadam/Pixel-Camera](#patches-ported-from-akshayykadampixel-camera)
- [Building](#building), [Releases](#releases), [License](#license)

## Getting started

| | |
|---|---|
| App | Google Pixel Camera, `com.google.android.GoogleCamera` |
| Version | `11.1.040.982810059.19`. The ported patches work only on this version. This repository's own patches were made and checked on it; they find their targets by strings and code shape rather than obfuscated names, so nearby versions may work, but that is untested. |
| Patcher | Morphe Manager or Morphe Desktop (Morphe patcher 2.8), or a manager built on it such as UPM 2.1 |
| Developed on | Pixel 10 Pro XL, Android 17 |

1. Get the Pixel Camera APK of the version above.
2. Add this bundle as a patch source in your Morphe manager: either the `.mpp` file from a
   [release](https://github.com/MethOS-32bit/GooglepixelCamerapatches/releases) (or your own
   [build](#building)), or the update link in [Releases](#releases).
   If you also have the Akshayykadam/Pixel-Camera bundle, remove it: its patches are already in this
   one, and would be applied twice.
3. Patch Pixel Camera and choose the patches you want. Each patch pulls in the patches it needs.
4. Install the patched app. With **Pixel Camera Clone (Non-Root)** it installs as
   `com.google.android.GoogleCamera.morphe`, next to the stock camera. Without it, the patched app
   replaces the stock camera, which on a Pixel needs root.
5. Open the camera and set things up. Most patches add a row to Pixel Camera's **Settings >
   General** (see [Where the settings are](#where-the-settings-are)).

To change which patches you use, or to update, patch the APK again and install it over the patched
app; your settings stay. (If Android refuses to install over it, the new build was signed with a
different key: uninstall the old one first, which clears its settings.)

## All patches at a glance

This repository's patches:

| Patch | What it does | Where to find it | On after patching? |
|---|---|---|---|
| [Three quick access controls per side](#three-quick-access-controls-per-side) | A third quick access control slot on each side of the viewfinder | Settings > Quick access controls | Yes (new slots start empty) |
| [Quick access save and erase buttons](#quick-access-save-and-erase-buttons) | Save the quick access sliders' positions and restore them when the camera starts | Buttons on the open quick access panel | Yes |
| [Bluetooth remote for quick access controls](#bluetooth-remote-for-quick-access-controls) | Open the panel and move its sliders from a Bluetooth remote, keyboard or controller | Settings > General > Bluetooth remote | Yes, once buttons are bound |
| [Zoom buttons work in every mode](#zoom-buttons-work-in-every-mode) | Tapping a zoom button always zooms to it (fixes taps doing nothing with the ported 10x zoom) | The zoom buttons | Yes, always |
| [Focal length cycling](#focal-length-cycling) | Tap a zoom button again to step through framings around it (1× → 1.2× → 1.5×, 5× → 6× → 8×, …) | The zoom buttons, with automatic lens selection | Yes, always |
| [Focus magnifier](#focus-magnifier) | A draggable 2× to 10× magnifier over the viewfinder to check focus | Magnifier button on the viewfinder; Settings > General > Focus magnifier | No |
| [Manual focus in video](#manual-focus-in-video) | A focus slider in every video mode | Right edge of the viewfinder in video modes | Yes (starts in auto focus) |
| [Focus distance readout](#focus-distance-readout) | Shows the focus distance while you focus by hand | Settings > General > Show focus distance | No |
| [Focus options in all photo modes](#focus-options-in-all-photo-modes) | Night Sight's Auto / Near / Far focus in every photo mode | Each photo mode's settings sheet | Yes (Auto) |
| [Replace Camera Coach with focus button](#replace-camera-coach-with-focus-button) | Turns the Camera Coach button into an Auto / Near / Far focus button | Settings > General > Focus button instead of Camera Coach | No |
| [Lock quick access controls open](#lock-quick-access-controls-open) | Keeps the Quick access panel open on the viewfinder | Settings > General > Keep quick access controls open | No |
| [Voice control](#voice-control) | Tap the mic and say a command, recognised offline: shutter, record, zoom, focus, modes, sliders and any setting by name | Mic button on the viewfinder; Settings > General > Voice control | Yes (the mic button shows) |
| [Select all in albums](#google-photos-select-all-in-albums) (Google Photos) | "Select all" in an album's ⋮ menu | Album > ⋮ > Select all | Yes |
| [Remove share limit](#google-photos-remove-share-limit) (Google Photos) | Share more than 200 items from Google Photos to other apps | Nothing to set | Yes |
| [Debug log](#debug-log) | Writes a troubleshooting file to Download/PixelCameraPatches | Settings > General > Debug log | No |
| [Burst camera](#burst-camera) | A burst camera: hold the shutter for hundreds of photos | **Burst** in the mode bar; Settings > General > Burst camera | Yes |
| [AutoSnap](#autosnap) | A camera with an always-on magnifier whose shutter waits for perfect focus | **AutoSnap** in the mode bar; Settings > General > AutoSnap camera | Yes |
| [Photo stamp](#photo-stamp) | Stamps your name and the date in a corner of each photo | Settings > General > Photo stamp | No |
| [Save photos to a folder](#save-photos-to-a-folder) | Moves new photos to a folder on a USB drive, SD card or cloud storage | Settings > General > Save photos to a folder | No |
| [Choose the gallery app](#choose-the-gallery-app) | Opens the thumbnail's photos in another gallery app instead of Google Photos | Settings > General > Gallery app | No (Google Photos until you choose) |

The 13 ported patches are listed in
[Patches ported from Akshayykadam/Pixel-Camera](#patches-ported-from-akshayykadampixel-camera).

## Where the settings are

**Settings > General**, just below **Storage**, gets these rows, depending on the patches you chose:

| Row | Kind | Patch |
|---|---|---|
| Focus magnifier | Switch, off by default | Focus magnifier |
| Focus magnifier settings | Opens a screen | Focus magnifier |
| Photo stamp | Switch, off by default | Photo stamp |
| Photo stamp settings | Opens a screen | Photo stamp |
| Show focus distance | Switch, off by default | Focus distance readout |
| Focus button instead of Camera Coach | Switch, off by default | Replace Camera Coach with focus button |
| Save photos to a folder | Opens a screen | Save photos to a folder |
| Gallery app | Opens a screen | Choose the gallery app |
| Voice control | Opens a screen with the command list | Voice control |
| Debug log | Switch, off by default | Debug log |
| Lock quick access controls open | Switch, off by default | Keep quick access controls open |
| Burst camera | Opens the burst settings | Burst camera |
| AutoSnap camera | Opens the AutoSnap settings | AutoSnap |
| Bluetooth remote | Opens a screen | Bluetooth remote for quick access controls |

Each switch sits right above its settings row; otherwise the order depends on the order the patches
ran in.

**Settings > Quick access controls** gets the third slot on each side (Three quick access controls
per side) and the **Save and erase buttons** switch (Quick access save and erase buttons).

The screens these rows open are part of this bundle and use Android's own settings style. On them,
tap a row to step to its next choice; switches turn on and off.

## Quick access controls

### Three quick access controls per side

Pixel Camera has **two** Quick access control slots per side of the viewfinder (`LEFT_1`, `LEFT_2`,
`RIGHT_1`, `RIGHT_2`), whatever the display size. This patch adds a third slot per side, so you can
pin **3 controls on the left and 3 on the right**. It is meant for the standard display size on a
Pixel 10 Pro XL.

**How to use it:** open **Settings > Quick access controls**. The Left and Right sections each show a
third slot. Drag a control from *Available* into it. New slots start empty, so your current
assignments stay as they are.

**Requirements:** the slot editor in Settings > Quick access controls must be available. Stock Pixel
Camera only shows it on the Pixel 11. On other Pixels, also choose the ported **Viewfinder Quick
Access Controls** patch, which unlocks it.

#### How it works

| Part | Stock | Patched |
|---|---|---|
| Slot enum | `LEFT_1, LEFT_2, RIGHT_1, RIGHT_2, AVAILABLE` | adds `LEFT_3`, `RIGHT_3` |
| Preferences | `pref_quick_access_slot_{left,right}_{1,2}_id` | adds `pref_quick_access_slot_left_3_id`, `pref_quick_access_slot_right_3_id` |
| Slot → preference map (loads and saves the settings) | 4 entries | 6 entries |
| Settings screen slot lists | `[LEFT_1, LEFT_2]`, `[RIGHT_1, RIGHT_2]` | the third slot added to each list |
| Viewfinder controller | reads 2 preferences per side | also reads the third preference |

The viewfinder layout needs no change. It already sizes each control as
`min(160dp, (available height − gaps) / count × 0.85)` and centers the column, so three controls per
side fit at the standard display size. "Viewfinder Quick Access Controls" replaces the viewfinder
controller class, so the controller edit is made in Morphe's finalize step, after every patch has run.

### Quick access save and erase buttons

Saves the positions of the sliders on the Quick access panel, and puts them back the next time the
camera starts.

**How to use it:** open the Quick access panel on the viewfinder. Two round buttons appear just below
the panel's bottom corners:

| Button | Where | What it does |
|---|---|---|
| Erase (trash can) | Bottom left | Deletes the saved positions. It does not move the controls. |
| Save (floppy disk) | Bottom right | Stores the current position of every control on the panel, replacing any earlier save. |

A short message confirms each save or erase ("Quick access controls saved", "Saved quick access
controls erased"). The buttons show only while the panel is open, and hide as soon as it closes.

Saved positions are applied the **first time the panel opens after the camera starts**; the sliders
show the restored positions. After that, changes you make are left alone until you save again.

**Settings:** Settings > Quick access controls > **Save and erase buttons**, right under the main
switch, turns the buttons on or off. It is on by default.

This works with two or three controls per side, with or without *Three quick access controls per
side*.

#### How it works

| Part | Change |
|---|---|
| Quick access controller | Implements `QuickAccessHost` from the extension, to read and set slider positions (as a finished drag), and to say whether the panel is visible (from the controller's state object). |
| Panel build | Tells the extension when the panel is built and when each control is bound to it, before its slider reads the position. |
| Panel hide | Tells the extension when the panel hides. The extension also checks the panel's visible state every 150 ms, because some parts of the app close the panel without the hide method. |
| Settings screen | Adds a switch row using the app's own switch composable, backed by a Compose `MutableState` so it updates when tapped. |

The buttons (44 dp, placed 40 dp below the panel's bottom edge and kept on screen), icons and
storage are in the extension. "Viewfinder Quick Access Controls" replaces the controller class, so
these edits are made in Morphe's finalize step.

### Lock quick access controls open

Keeps the Quick access panel on the viewfinder, so its sliders are always there to adjust.

**How to use it:** turn on Settings > General > **Keep quick access controls open**. The panel opens when
the camera starts and opens again whenever it closes (a tap elsewhere, its timeout, a mode change). With
Voice control, "lock controls" and "unlock controls" do the same. Where Pixel Camera doesn't show the
panel (some modes, while recording) it stays closed.

#### How it works

The extension (`quickaccess.QuickAccessLock`) checks a few times a second whether the panel is open,
using the panel hooks of Quick access save and erase buttons, and opens it through the shared Quick access
controller hook (the one the Bluetooth remote and Voice control use), with a one-hour timeout.

### Bluetooth remote for quick access controls

Controls the Quick access panel from buttons on a paired Bluetooth device: a media remote, keyboard,
game controller or shutter remote.

**How to set it up:**

1. Pair the device in Android's Bluetooth settings.
2. Open Settings > General > **Bluetooth remote**.
3. Next to an action, tap **Set button**, then press the button on the device. Tap **Cancel** (or the
   phone's Back key) to stop waiting, or **Clear** to remove a binding.

| Action | What it does |
|---|---|
| Open or close quick access controls | Opens the panel, or closes it. |
| Select next control / Select previous control | Moves the selection across the controls on the panel, left side first. |
| Increase selected control / Decrease selected control | Moves the selected control's slider by the step size. Holding the button repeats. |

**Using it:** with the camera open, press a bound button.

- If the panel is closed, any action opens it, and that press only opens it.
- A label at the top of the viewfinder shows the selected control and its position, for example
  `Brightness 62% (2 of 6)`.
- In some modes and while recording, Pixel Camera keeps the panel closed, and the label says so.

**Settings** (on the same screen):

| Setting | Choices |
|---|---|
| Use Bluetooth remote | On (default) or off. Off keeps the bindings. |
| Step size | 1, 2, 5 (default), 10 or 20% of the slider per press |
| Keep the panel open for | 10 seconds, 30 seconds (default), 1 minute or 5 minutes after the remote opens it |

A binding is tied to the device it was made with, and still works after the device reconnects.
Buttons work only while the camera screen is open. A bound button no longer does what it did before
in the camera; for example, a bound volume button no longer takes a photo.

This patch includes **Quick access save and erase buttons**, whose hooks it uses to read and move the
controls. The save and erase buttons can still be turned off in Settings > Quick access controls.

#### How it works

| Part | Change |
|---|---|
| Key events | The camera activity's `dispatchKeyEvent` (a final AndroidX method in its superclass chain) asks the extension first; bound buttons are handled and not passed on. |
| Quick access controller | Reports itself to the extension when created, and implements `QuickAccessPanel`: open through the controller's own "show for a time" method, close through its hide method. |
| Settings | A General row opens the extension's Bluetooth remote screen. |

## Zoom

### Zoom buttons work in every mode

Tapping a zoom button (0.5×, 1×, 2×, 5×, 10×, …) always zooms to it, in every mode. It is on whenever
the patch is applied; there is no setting.

It fixes a bug in the ported **10x Viewfinder Quick Zoom** patch, which replaces Pixel Camera's zoom
button tap handler with its own. In two cases that handler sends every tap except on the second button
to 1.0×, so tapping 2× or 5× does nothing while you are at 1×:

- when Pixel Camera's **Manual lens selection** setting is on (then it happens in every mode), and
- in modes whose zoom buttons are exactly three stops starting at 1× (no 0.5× button).

Without 10x Viewfinder Quick Zoom, Pixel Camera's own handler has no such bug, and this patch changes
nothing. Choose it whenever you use 10x Viewfinder Quick Zoom.

#### How it works

Right after the replaced handler asks `TomteInitHelper.isManualLensActive`, the patch jumps to its
normal path: read the tapped button's zoom from the list of zoom stops and zoom there. The 1× button
still cycles focal lengths where that is turned on (*Focal length cycling*, or 10x Viewfinder Quick
Zoom's own setting). The call and its result are replaced in place, so nothing that jumps to them
breaks. The 10x zoom patch replaces the class, so the edit is made in Morphe's finalize step.

### Focal length cycling

Tapping a zoom button again steps through framings around it, like switching between prime lenses,
and then back to the button's own zoom:

| Button | Taps | Framing (on a Pixel, 1× = 24 mm) |
|---|---|---|
| 0.5× | 0.5× → 0.6× → 0.7× → 0.5× | 12 → 14 → 17 mm |
| 1× | 1× → 1.2× → 1.5× → 1× | 24 → 28 → 35 mm |
| 2× | 2× → 3× → 3.5× → 2× | 48 → 72 → 85 mm |
| 5× | 5× → 6× → 8× → 5× | 120 → 144 → 192 mm |
| 10× | 10× → 15× → 20× → 10× | 240 → 360 → 480 mm |
| any other button | its zoom → 1.25× it → 1.5× it | |

Tapping a button while the zoom isn't on one of its steps (for example, coming from another lens, or
after pinching) goes to the button's own zoom, as usual. The buttons show Pixel Camera's own numbers;
the zoom readout shows where you are.

**How to use it:** with Pixel Camera's **Manual lens selection** off (automatic, the default), tap a zoom
button, then tap it again to step on. With Manual lens selection on, the buttons pick lenses, and taps
are left alone. There is no other setting; to turn it off, patch again without it.

The ported "10x Viewfinder Quick Zoom" patch has its own 1× cycling setting. This patch works with or
without it: when that setting is on, its 1× cycling is used and this patch handles the other buttons.

#### How it works

When a zoom button is tapped, the viewfinder's zoom controller compares the button's zoom value with
the current zoom and, if they differ, animates to it with the method that logs `zoomTo`. The patch
finds that comparison by its shape (a zoom stop read from a `List`, `(Float, float) → boolean`, then
the `zoomTo` animation) and passes the tapped value through a small added method first, which asks
the extension (`FocalLengthCycling`) for the zoom to go to. A zoom within 3% of a step counts as on
it. Manual lens selection is read from Pixel Camera's `pref_manual_lens` setting. The comparison is
replaced in place, so branches that jump straight to it still run the new code. "10x Viewfinder Quick
Zoom" replaces the zoom button class, so the edit is made in Morphe's finalize step.

## Focus

### Focus magnifier

A round magnifier over the viewfinder that shows the area under its centre up close, to check
whether it is in focus.

**How to use it:**

- **Turn it on or off** with the magnifier button at the top right of the viewfinder (it turns blue
  while the magnifier is on), or with the **Focus magnifier** switch in Settings > General. They are
  the same setting, so they always agree. It is off by default.
- **Drag** the magnifier to check another spot. It starts in the middle of the viewfinder, and stays
  where you leave it, also the next time the camera opens.
- **Tap** the magnifier to focus at its centre (the small crosshair).
- **Long-press** the viewfinder button to open the magnifier settings.

The magnification is shown at the bottom of the magnifier.

**Settings** (Settings > General > **Focus magnifier settings**, or long-press the button):

| Setting | Choices |
|---|---|
| Show focus magnifier | The same on/off switch |
| Show button on the viewfinder | On (default) or off, if you only want the Settings switch |
| Magnification | 2×, 3×, 5× (default), 8× or 10× |
| Size | Small (140 dp), medium (180 dp, default) or large (240 dp) |
| Move back to the middle | Puts the magnifier back in the centre of the viewfinder |

It works in Pixel Camera's camera screens, including the one opened from the lock screen. It
magnifies the live preview, so at high magnification it shows the preview's pixels rather than the
full photo resolution; that is enough to see whether the subject is sharp.

#### How it works

- Pixel Camera doesn't draw the preview into its viewfinder view: it posts each frame straight onto a
  separate layer (`gca-viewfinder-sc`), so screen-copy methods such as `PixelCopy` find nothing to
  read. The patch adds one call at the start of the method that posts those frames
  (`SurfaceControlBufferFlinger.d`), which hands each frame to the magnifier while it is showing.
- The magnifier draws the part under it straight from the frame's buffer as a hardware bitmap, with
  no copying, undoing the frame's crop, rotation and scaling.
- If no frames arrive that way, it falls back to `PixelCopy` from the viewfinder view. It skips the
  face box overlay (also a full-screen surface) and any surface that gives only empty frames. If it
  still can't read the preview, it says **Can't read the preview** with an error code.
- A startup content provider starts the extension with the app; it serves no data. The extension
  adds the magnifier and the button to the camera screen when it opens. The patch adds the provider,
  the settings screen and the two General rows.

### Manual focus in video

Adds a focus slider to the right edge of the viewfinder in every video mode (Video, Cinematic, Slow
motion, Time lapse, Night Sight video, Pan), before and during recording.

| Control | What it does |
|---|---|
| Label at the top | Shows `AF`, or the focus distance in manual focus (`∞`, `2.5m`, `30cm`). Tap it to switch between auto and manual focus. |
| Track | Drag to focus: the top is the closest distance the lens can focus, the bottom is infinity. Dragging switches to manual focus. |

Each video mode starts in auto focus. There is no setting; it is there whenever the patch is
applied.

#### How it works

- Every `CameraDevice.createCaptureRequest`, `CaptureRequest.Builder.build` and
  `CameraCaptureSession.setRepeatingRequest` call in the app goes through the shared camera hooks
  (`CameraRequests`), which make the same call.
- In auto focus nothing is changed: the requests go to the camera exactly as the app made them.
- While manual focus is on in a video mode, the extension (`VideoFocus`) sets `CONTROL_AF_MODE` to off
  and `LENS_FOCUS_DISTANCE` to the slider's distance, scaled to the camera's
  `LENS_INFO_MINIMUM_FOCUS_DISTANCE`.
- When the slider moves, the current preview/recording request is rebuilt and set as the repeating
  request again, so focus changes straight away, including while recording. The app's capture
  callback only knows its own request objects, so the new request reports through a wrapper: it
  passes each frame on with the app's original request, and hides the ends of the sequences it
  replaced.
- The mode switcher reports each mode it switches to. The method is found in the class that logs
  `CameraModeController not ready; cannot perform supermode switch.`, also when another patch (such
  as Camera Looks Backport) has added its own call to it.
- Photo modes are not changed. Log lines are tagged `MorpheCamera`.

### Focus distance readout

Shows the distance the lens is focusing at, at the top of the viewfinder, while you focus by hand:
`0.45 m`, `1.25 m`, `12.5 m`, `∞`. It fades out 1.5 seconds after the last change.

**How to use it:** turn on Settings > General > **Show focus distance** (off by default), then focus by
hand, for example with the slider from **Manual focus in video**. It works with any manual focus that
sets the distance on the camera's preview/recording requests.

#### How it works

- The shared camera hooks pass each new preview/recording request to the extension (`FocusReadout`),
  including the ones re-issued by Manual focus in video.
- When `CONTROL_AF_MODE` is off and `LENS_FOCUS_DISTANCE` changes, the distance is shown. The request
  gives diopters, so the distance in meters is 1 / diopters.
- The switch is read each time the camera comes back to the screen.

### Focus options in all photo modes

Shows Night Sight's **Focus** setting in the settings sheet of every photo mode: Photo, Portrait,
Night Sight, Action Pan, Panorama, and photos taken for other apps.

| Setting | Focus |
|---|---|
| Auto | The camera's auto focus, as usual |
| Near | Fixed at 0.5 m (people close by) |
| Far | Fixed at 1 m and beyond (landscapes) |

**How to use it:** open the settings sheet of a photo mode (the settings button on the viewfinder)
and pick Auto, Near or Far. The app keeps one setting per camera (back and front), and resets it to
Auto when you leave Night Sight.

#### How it works

- The Focus setting is shown when a predicate says the mode is Night Sight (`mode.equals(NIGHT_SIGHT)`,
  after checks on the camera). That call is replaced with `FocusPresets.showFocusOption`, which accepts
  every photo mode. The call is found by the camera checks (`E()` and `B()`) just before it.
- The app keeps the setting in `pref_af_mode_back` and `pref_af_mode_front`, and only Night Sight
  applies it. In the other photo modes the extension (`FocusPresets`) applies it through the shared
  camera hooks, with the distances the app uses for Night Sight: 2 diopters for near and 1 for far on
  the back camera.

### Replace Camera Coach with focus button

Turns the Camera Coach button at the top of the viewfinder into a focus button in photo modes. Tap it
to go Auto → Near → Far → Auto. It shows the same icons as the Focus setting, and changes the same
setting.

**How to use it:** turn on Settings > General > **Focus button instead of Camera Coach** (off by
default). This patch needs (and pulls in) **Focus options in all photo modes**.

#### How it works

- The Camera Coach button (the view with id `gemini_icon`) is a FrameLayout. The focus button is
  added inside it and the Coach icon is hidden, so the focus button sits where Coach was and Coach
  can't be opened. A layout listener keeps the Coach icon hidden when the app shows it again.
- If there is no Coach button (for example, Camera Coach is turned off), the focus button is shown at
  the top right of the viewfinder instead.

## Voice control

A mic button at the top left of the viewfinder. Tap it, say one command, and the camera does it. The
speech is recognised on the phone with Android's on-device speech recognition, so it works offline;
nothing is sent anywhere.

**How to use it:** tap the mic (it turns red while it listens), then say a command, such as "take a
photo", "zoom 5", "focus 2 metres", "night sight" or "timer 3". A label at the top of the viewfinder
shows what it did. Long press the mic, say "help", or open Settings > General > **Voice control** for the
settings and the full list of commands.

**Requirements:** the microphone permission for the camera (it asks the first time; Pixel Camera
usually has it already for video sound) and offline speech for your language. On a Pixel it is
normally installed; if the label says offline speech isn't downloaded, tap **Download offline speech**
on the Voice control screen, or in Android Settings search for "On-device recognition".

| Say | What happens |
|---|---|
| "Take a photo", "cheese", "shoot" | Presses the shutter |
| "Start recording" / "stop" | Starts or stops a video; switches to Video first if needed |
| "Take a photo in 5 seconds", "countdown 10" | A photo after a countdown |
| "Take 10 photos", "take 5 photos every 2 seconds" | A series of photos, 1 second apart unless you say |
| "Take a photo every 30 seconds", "interval 1 minute" | Interval shooting until you say "stop" or "cancel" |
| "Record for 30 seconds", "record 2 minutes" | A video that stops by itself |
| "Cancel", "stop" | Stops a countdown, series, interval or timed video |
| "Zoom 5", "zoom two point five", "10x", "zoom in", "zoom out", "ultra wide" | Zooms, within the camera's limits |
| "Focus" | Focuses on the middle of the picture |
| "Focus 2 metres", "focus 50 cm", "focus 6 feet", "focus infinity", "focus close" | Locks focus at that distance |
| "Auto focus" | Back to Pixel Camera's own focus |
| "Brightness 60", "shadows up", "white balance max", "brightness reset" | Moves a slider on the Quick access panel |
| "Open controls", "close controls" | Opens or closes the Quick access panel |
| "Lock controls", "unlock controls" | Keeps the panel open or lets it close (needs Lock quick access controls open) |
| "Switch camera", "selfie", "back camera" | Switches cameras |
| "Night Sight", "portrait mode", "video", "photo mode", "slow motion", "time lapse", "panorama" | Switches mode |
| "Timer 3", "timer off", "flash off", "flash auto", "grid", "ratio 16 by 9", "turn on top shot" | Picks that option on the screen or on Pixel Camera's settings panel |
| "Tap …", "turn on …", "turn off …" | Taps anything on the screen with that name |
| "Zoom 2 then take a photo", "night sight and then take a photo" | Several commands joined by "then" or "and", one after another |
| "Keep listening", "stop listening" | Turns keep listening on or off |
| "Help", "what can I say" | Opens the command list |

**Keep listening:** with **Keep listening** on (Voice control screen), one tap on the mic keeps it
listening (it turns green) and runs command after command until you tap it again, say "stop listening",
or leave the camera. **Only after "camera"** makes it act only on what starts with "camera" ("camera,
take a photo"), so talk near the phone is ignored. With the voice input screen, that screen opens again
after each command. Some phones play a short sound each time listening restarts.

"Please", "camera" or "hey camera" before a command are fine, and numbers can be said as words or
digits. The Voice control screen also has **Show the mic button**, **Listen** (in the viewfinder, or
Android's voice input screen over the camera), **Test and log** (tests speech recognition away from the
camera and shows what was tried; **Copy log** copies it to send) and **Step size** (how far "up" and
"down" move a slider: 5, 10 or 20%).

Things to know:

- **Any other setting** is found by the name Pixel Camera gives it on screen, the name TalkBack reads
  out. If it isn't on screen, the viewfinder's settings panel is opened and searched too. If a command
  says "not found on screen", say the name exactly as it is shown.
- **Sliders** work for the controls on the Quick access panel; choose which are there in Settings > Quick
  access controls. "Exposure" also means brightness, and "temperature" white balance.
- **While a video records**, the microphone may be busy with the video's sound, so voice commands may
  not work until it stops; tap the shutter to stop.
- A **focus distance** stays until you say "auto focus" or close the camera. Fixed-focus cameras (some
  front cameras) ignore it.
- Pixel Camera's own settings screens (Settings > …) aren't voice controlled; the mic works on the
  viewfinder.
- Countdowns, series and intervals stop when you leave the camera. Keep the screen on for long
  intervals.

#### How it works

- Recognition uses `SpeechRecognizer.createOnDeviceSpeechRecognizer` (offline), first with the phone's
  language, then the recogniser's default language (and US English for other English variants). If the
  on-device recogniser refuses (for example error 5, or a missing language), the default recogniser
  (Google's on Pixels) is used with `EXTRA_PREFER_OFFLINE`, which stays offline when its offline speech
  is installed. The setup that works is used first next time.
- If none of them works in the viewfinder (error 5, "client", on some phones while the camera is open),
  the mic opens Android's own voice input screen (`RecognizerIntent.ACTION_RECOGNIZE_SPEECH`, offline
  preferred) from a see-through screen over the camera; the camera pauses meanwhile, and the command
  runs a moment after it is back. This is remembered (Settings > General > Voice control > Listen). The recogniser's guesses are matched against the
  commands (extension `voice.VoiceCommands`).
- **Shutter, record and "focus"** press Pixel Camera's own remote control keys: the camera listens for
  `com.google.android.apps.camera.remotecontrol.remotekey` (what a Pixel Watch's camera remote sends),
  and the patch reports that receiver to the extension when it is created. Key 1 is the shutter, key 2
  taps to focus in the middle.
- **Zoom**: the patch makes the zoom controller (the class whose `zoomTo` animation the zoom buttons
  use) report itself and implement `ZoomController`: the current zoom, the same `zoomTo` call a zoom
  button makes, and the minimum, maximum and normalization factor from its `ZoomUiConfig`.
- **Keep listening** starts the recogniser again after each result; silence restarts it straight away,
  and other errors are retried a few times with a growing pause before it stops.
- **Countdowns, series, intervals and timed videos** are timers in the extension that press the shutter
  key; "stop" and "cancel" clear them.
- **Focus distances** go through the shared manual focus code (the same as Manual focus in video).
- **Sliders** go through the Quick access controller, shared with the Bluetooth remote (which is why
  this patch includes Quick access save and erase buttons).
- **Modes, switching cameras and other settings** are tapped on screen. Classic views are read
  directly; Pixel Camera's Jetpack Compose parts are read through the node tree TalkBack uses and tapped
  with its click action.

## Extra cameras

Burst and AutoSnap are separate camera screens inside Pixel Camera, opened from chips added at the
end of the photo modes in the mode bar (after Photo, Night Sight, Panorama and the others). Tap the
chip to open the camera; swiping the mode bar doesn't stop on it. Each screen has **✕** (close, back
to Pixel Camera) at the top left, **⚙** (its settings) at the top right, and **⟲** (switch between
the back and front camera) next to the shutter.

They run their own Camera2 session, so Pixel Camera's HDR+ processing, Looks, Night Sight and other
effects are not applied to their photos. If Pixel Camera is still releasing the camera when one
opens, it retries for a few seconds before showing "Camera unavailable".

### Burst camera

Pixel Camera 11 has no burst mode (holding the shutter records video). This adds a burst camera.

**How to use it:** tap **Burst** in the mode bar (or **Open burst camera** in Settings > General >
Burst camera). Hold the shutter to shoot and let go to stop. The top of the screen counts the photos
and the rate; the ring around the shutter shows progress towards the photo limit. When you stop, a
message says how many photos were saved.

**Settings** (Settings > General > **Burst camera**, or ⚙ on the burst screen):

| Setting | Choices |
|---|---|
| Burst speed | Max (as fast as the camera delivers, default), or 30, 20, 15, 10, 5, 2 or 1 per second |
| Photos per burst | 50, 100, 200 (default), 500, 1000 or no limit |
| Resolution | Highest, 12 MP (default), 8, 5 or 2 MP. Smaller photos allow faster bursts. |
| JPEG quality | 100, 95 (default), 90, 85 or 75 |
| Processing | Fast (preview pipeline, keeps up the speed; default) or high quality (still capture pipeline) |
| Focus | Continuous (default), or lock at the start of the burst |
| Exposure | Auto (default), or lock exposure and white balance at the start of the burst |
| Shutter | Hold to shoot (default), or tap to start and tap to stop |
| Shutter sound | Off (default) or on |
| Save to | A new folder per burst, `DCIM/Burst/BURST_<time>` (default), or `DCIM/Camera` |
| Burst in the mode bar | Show (default) or hide. Takes effect the next time the mode bar is filled (switch modes or reopen the camera). |

Photos are encoded by the camera hardware and saved on background threads, named
`BURST_<time>_0001.jpg` onwards. If saving falls behind and the memory buffer fills, frames are
skipped rather than slowing the shutter; the final message says how many.

### AutoSnap

A camera that waits for perfect focus. It works like a normal camera, with two differences:

- **The focus magnifier is always on.** It shows the area under it up close and can't be turned off.
- **The shutter waits for focus.** With Auto shoot on, pressing the shutter takes the photo by itself
  the moment the area in the magnifier is at its sharpest.

**How to use it:**

1. Tap **AutoSnap** in the mode bar (or **Open AutoSnap camera** in Settings > General > AutoSnap
   camera).
2. Put the magnifier on your subject: drag it, or tap the viewfinder where you want it. In auto focus
   the camera focuses where the magnifier is; tap the magnifier to make it focus again. The
   magnifier's ring turns **green** when that area is in focus.
3. Press the shutter.
   - With **Auto shoot on** (default), the shutter turns red, the ring turns **yellow** and the top of
     the screen says "Waiting for perfect focus…". Focus (or let the camera focus) and hold steady:
     the photo is taken by itself, with a flash on the screen and the shutter sound. Press the shutter
     again to stop waiting.
   - With **Auto shoot off**, the photo is taken straight away.

**Controls under the viewfinder:**

| Control | What it does |
|---|---|
| AUTO SHOOT ON / OFF | Switches auto shoot (yellow when on). |
| AUTO FOCUS / MANUAL FOCUS | Switches between the camera's auto focus and the focus slider. Hidden for a camera that can't focus (most front cameras). |
| 2× … 10× | Steps through the magnifications. |
| Focus slider (manual focus) | From ∞ (left) to the closest the lens can focus (right), with the distance shown on the right (`∞`, `1.2 m`, `35 cm`). |

**When it shoots:**

- **Auto focus:** once the camera reports it is focused, the picture in the magnifier has been steady
  for a few frames, and it is about as sharp as it has been since you pressed the shutter.
- **Manual focus**, or a camera without auto focus (focus by moving the phone closer or further
  away): turn the slider (or move) until the subject is sharp, and stop there. It shoots once the
  sharpness has clearly risen (since you pressed the shutter, or in the seconds just before) and has
  held steady at its best for about a quarter of a second. If you go past focus and come back, it
  still waits for the best point. If you had already focused before pressing the shutter, it shoots
  shortly after the press.
- It never shoots a subject that has stayed equally blurry the whole time, or after you've drifted out
  of focus again.
- If nothing is sharp in time, it stops waiting after the time in the settings ("Stopped waiting for
  focus").

**Settings** (Settings > General > **AutoSnap camera**, or ⚙ on the AutoSnap screen):

| Setting | Choices |
|---|---|
| Auto shoot | On (default): the shutter waits for perfect focus. Off: the shutter shoots straight away. |
| Focus | Auto, at the magnifier (default), or manual with the focus slider |
| How strict auto shoot is | Strict (only the sharpest moment), normal (default) or relaxed (shoots sooner, sometimes a little before the very sharpest point) |
| Magnification | 2×, 3×, 5× (default), 8× or 10× |
| Magnifier size | Small, medium (default) or large |
| Stop waiting after | 15 seconds, 30 seconds, 1 minute (default) or never |
| JPEG quality | 100, 95 (default) or 90 |
| Shutter sound | On (default) or off |
| AutoSnap in the mode bar | Show (default) or hide |

The magnifier's position, the focus slider and the chosen camera are remembered.

#### How it works

- The session has three streams: the viewfinder, YUV frames at viewfinder resolution (up to
  1440 × 1080) for the magnifier and the sharpness measurement, and full-size JPEG photos.
- The magnifier image is made from the YUV frames: the area under the magnifier, turned and mirrored
  as the viewfinder shows it, one frame pixel per magnifier pixel where the frame has the detail.
- On every frame, the sharpness of that area is measured: the mean squared brightness difference
  between neighbouring pixels, divided by how much the brightness varies. It rises as edges get
  crisper, and depends little on exposure or on how much contrast the subject has. The scores are
  only compared with each other, smoothed over a few frames.
- In auto focus, the focus area (`CONTROL_AF_REGIONS`) follows the magnifier, and the camera's
  `CONTROL_AF_STATE` must be focused before it shoots. In manual focus, `CONTROL_AF_MODE` is off and
  `LENS_FOCUS_DISTANCE` follows the slider.
- The photo is a still capture with the same focus settings. Photos are saved to `DCIM/Camera` as
  `AUTOSNAP_<time>_0001.jpg`.

## Photos

### Photo stamp

Stamps your name and the date onto each photo, in the corner you choose.

**How to use it:**

1. Open Settings > General > **Photo stamp settings**.
2. Type your name and tap **Save** (the name is also saved when you leave the screen). Leave it empty
   to stamp only the date.
3. Pick the date format, time, font, size, colour and position. The preview at the top shows the
   result.
4. Turn on **Stamp photos** on that screen, or the **Photo stamp** switch in Settings > General
   (they are the same setting; off by default).
5. Take photos. A few seconds after each photo is saved, the stamp is added to it.

| Setting | Choices |
|---|---|
| Name | Any text, or empty for the date only |
| Date format | `dd/MM/yyyy` (default), `MM/dd/yyyy`, `yyyy-MM-dd`, `d MMM yyyy`, `MMM d, yyyy`, `EEE d MMM yyyy`, `d MMMM yyyy`, `dd.MM.yy`, `'yy MM dd` (film camera style), or no date. Each is shown with today's date. |
| Time | None (default), 24-hour (14:05), 12-hour (2:05 PM), or 24-hour with seconds |
| Font | Sans serif (default), serif, monospace, condensed, light, typewriter, handwriting, casual or small caps |
| Bold | Off (default) or on |
| Size | Small, medium (default), large or extra large. Scaled to the photo, so it looks the same at any resolution. |
| Colour | White (default), yellow, orange (film date), red or black, with a soft shadow |
| Position | Top left, top right, bottom left or bottom right (default) |

With both a name and a date, the name is on the first line and the date (and time) on the second.

Things to know:

- The stamp becomes part of the photo; the unstamped original is not kept.
- Only photos taken while the stamp is on are stamped. Older photos are never changed.
- The date is when the photo was taken, from its EXIF data.
- The stamp is upright for the way the photo is shown, whichever way the phone was held.
- Only JPEG photos are stamped, not RAW (DNG).
- The photo is re-encoded at JPEG quality 95, so it may change slightly in size.
- The camera's own thumbnail may show the photo without the stamp until it reloads.
- Ultra HDR photos keep their HDR data (on Android 14 and later), but the stamp itself isn't adjusted
  for HDR, so it can look a little brighter or dimmer on an HDR screen.
- A very large photo that doesn't fit in memory is left unstamped.

#### How it works

- The extension watches the photo library while the camera runs. When a new JPEG of the app has been
  unchanged for 5 seconds (the camera may first save a quick version and replace it when processing
  finishes), it decodes it, draws the text and encodes it again.
- The original EXIF segment (camera, settings, location, orientation) is put back into the new JPEG,
  followed by a JPEG comment that marks it as stamped, so no photo is stamped twice. If the camera
  later replaces the photo with a new version, the new version is stamped.
- The photo is written back in place. If writing fails, the original is written back.
- No app code is changed. The patch adds a startup content provider (it starts the watcher and serves
  no data), the settings screen and the two General rows.

### Save photos to a folder

Moves each new photo to a folder you choose, on a USB drive, SD card or cloud storage, and removes it
from the phone.

**How to use it:**

1. Open Settings > General > **Save photos to a folder**.
2. Tap **Choose folder** and pick a folder in the system folder picker. Make or pick a folder inside
   the drive; Android doesn't allow choosing the top level of a drive. A folder on the phone itself
   saves no space.
3. Turn on **Move new photos to the folder**. Turning it on without a folder opens the picker first.

Things to know:

- Pixel Camera still writes each photo to the phone first. When a new photo from the camera is
  finished and hasn't changed for 4 seconds, it is copied to the folder. The copy's size is checked,
  then the phone copy is deleted.
- Only photos taken after the switch was turned on are moved. Videos are not moved.
- If the folder can't be reached (for example, the USB drive is unplugged), photos stay on the phone,
  and a message says so once. They are moved the next time the camera is open and the folder is
  available.
- After a photo is moved, the camera's thumbnail can't open it any more. Open it from the folder
  instead.

#### How it works

The extension watches the photo library while the camera runs, copies each finished photo with the
system's document API, checks the copy's size and deletes the phone copy. No app code is changed. The
patch adds the settings row, the settings screen and a startup content provider (it starts the
watcher and serves no data).

### Choose the gallery app

Opens the photo behind the thumbnail (the round preview next to the shutter) in the gallery app you
choose, instead of Google Photos. That can be any gallery app, or a patched Google Photos installed
under another package name, such as Morphe's `app.morphe.android.apps.photos`.

**How to use it:**

1. Open Settings > General > **Gallery app**.
2. Tap an app in the list. It shows Google Photos (the default) and every installed app that can open
   photos, such as a patched Photos, Fossify Gallery, Aves or Samsung Gallery, each with its package
   name under it (a patched Photos is also called "Photos"). A ✓ marks the chosen app.
3. Take a photo and tap the thumbnail: it opens in that app.

To go back to Google Photos, choose **Google Photos (default)**.

**A patched Google Photos** (any app that handles Google Photos' review actions) opens exactly like
Google Photos: straight to the new photo, also while it is still processing, and in secure mode on the
lock screen. Keep the stock Google Photos installed and enabled (on a Pixel it is a system app):
Pixel Camera checks for it before it opens the thumbnail at all.

Things to know for other gallery apps:

- **Google Photos still opens while the phone is locked** (including the camera opened from the lock
  screen). Only Google Photos has the secure mode that shows just the photos you took in that session,
  so other apps are not used there.
- If the chosen app can't open a file (for example, a gallery that doesn't play videos), Google Photos
  opens it instead. If the chosen app is uninstalled, Google Photos opens, and the list shows it as not
  installed.
- The other app opens the photo the camera has saved so far. If you tap the thumbnail the moment you
  take a photo, it may show the quick version before processing finishes, or not find the photo yet;
  wait a second and open it again.
- The thumbnail's open animation is made for Google Photos, so with another app it may just fade.

#### How it works

- When the thumbnail is tapped, Pixel Camera builds an intent for Google Photos (a Photos-only review
  action with the photo's MediaStore URI) and starts it. The patch passes that intent through the
  extension (`GalleryApp`) first, at the start of the method that starts it (found by the
  `photos:filmstrip_transition_view` transition name).
- If the chosen app handles that intent (a Google Photos build), only the package changes. The app also
  gets read access to the photo and to the camera's "still processing" URI; Google Photos itself gets
  that through Google's signature, which a patched build doesn't have.
- Otherwise the intent becomes a plain `ACTION_VIEW` of the same URI and type, for that app, with read
  access to it.
- The manifest gets the settings screen and `<queries>` entries for apps that view images and videos
  and for Google Photos' review actions, which Android 11 and later need so the camera can see and
  start those apps.
- This works with or without Camera Looks Backport, which has its own gallery hook that only acts on
  intents for Google Photos.

## Google Photos patches (from MGP Patch)

The Google Photos patches of [MGP Patch](https://github.com/Akash-Sriram/morphe-google-photos) by
Akash Sriram (GPL-3.0), at upstream commit `6fe105e` (MGP Patch 1.20.0, December 2026), so one bundle
patches both Pixel Camera and Google Photos. They are MGP Patch's own code; see
[Changes from MGP Patch](#changes-from-mgp-patch) for the few changes. For help with these patches,
see [MGP Patch's documentation](https://github.com/Akash-Sriram/morphe-google-photos).

**How to use them:** if you also have the MGP Patch bundle in your Morphe manager, remove it, or each of
these patches is listed twice. Then patch the Google Photos APK (the APKM bundle is fine) with this
bundle: choose the patches you want, keeping **GmsCore support** for a normal (non-root) install, and
install it over your patched Photos. Settings are in Google Photos > Settings > **Morphe settings**.

| Patch | What it does | On by default |
|---|---|---|
| GmsCore support | Works with GmsCore / MicroG and installs as `app.morphe.android.apps.photos` next to stock Photos | Yes |
| Morphe settings | The Morphe settings hub inside Google Photos settings: diagnostics, session logs and the other patches' settings | Yes |
| AMOLED dark theme | True black dark surfaces; light mode unchanged | Yes |
| Auto-download AI models | Downloads Gemini Nano, Magic Eraser and editing models ahead, so on-device AI tools work without waiting | No |
| Custom branding | Changes the app name, and optionally the launcher icon and in-app logos | No |
| DCIM & backup folder control | Camera/DCIM folders aren't backed up unless you turn it on; independent folder backup controls and upload badges | Yes |
| External storage & USB media scanner | Shows photos and videos on USB drives and external storage | Yes |
| Floating tab bar | Floating menu bar styles (Stock, Compact, Minimal) | Yes |
| Google Photos toolkit | Native Media Toolkit, Safe Offload, Storage Cleaner and a resumable batch export queue | Yes |
| Phenotype flag manager | An in-app feature flag manager with curated presets | Yes |
| Remove telemetry & analytics | Removes the advertising ID permission and analytics receivers | Yes |
| Restore Made for You & creation downloads | The Made for You carousel in Create, and saving Creations and Stories on the phone | Yes |
| Share privacy & EXIF scrubber | Removes tracking parameters from shared links, and optionally location and other EXIF data from shared photos | Yes |
| Spoof features | Spoofs a Pixel XL / Pixel 5 for unlimited backup and Pixel features | Yes |
| Story fonts & Memory carousel | Google Sans fonts for stories (downloaded from Google Fonts when needed) and the Memory carousel style | Yes |
| Timeline folder filter | Choose which device folders appear in the main timeline | Yes |

#### Changes from MGP Patch

- `Patch<*>` became `Patch` in `BaseCheckEnvironmentPatch.kt` and `GmsCoreSupportPatch.kt`, for the
  newer patcher (2.8.2) this bundle uses.
- The Google Sans font files aren't included (Google's fonts, not openly licensed); the patched app
  downloads them from Google Fonts when a story needs them, as MGP Patch does when they're missing.
- The extension (`photos-extension/`, MGP Patch's `extensions/shared/library`) is built without
  shrinking, and MGP Patch's patch list and string check tools are left out.
- *Share privacy & EXIF scrubber* no longer opens the shared photos on the main thread, which froze
  the share sheet ("not responding") with many or large items: it cleans them on a background thread
  for up to 2.5 seconds, skips types it doesn't clean (anything but JPEG, such as RAW and videos)
  without opening them, and shares the rest uncleaned with a message saying how many.
- *Remove share limit* and *Select all in albums* use the same Google Photos entry
  (`AppCompatibilities.GOOGLE_PHOTOS`).

## Google Photos: Remove share limit

A patch for **Google Photos** (not Pixel Camera), in the same bundle. Developed on Google Photos
8.3.0.1035852144.

Google Photos refuses to share more than 200 items to other apps: "Selection too large. You can share up
to 200 items this way." With this patch there is no count limit when sharing to apps (Quick Share, a
file manager, a messaging app…).

**How to use it:** select **Remove share limit** when you patch Google Photos with this bundle, along
with the [Google Photos patches from MGP Patch](#google-photos-patches-from-mgp-patch) you want.

Things to know:

- **Create link** keeps its limit of 500: Google's servers make the link and would refuse more.
- Photos still checks the actual size of the share: Android can only pass so much to another app at
  once. That check shows a similar "Selection too large" dialog, at roughly 800 to 2000 items depending
  on the items. Share in batches below that.
- The receiving app has to cope with that many items; some apps take a while.

#### How it works

The 200 is a server-set flag read by a static getter, next to the getter for the link limit, in the
method that shows the "selection_too_large_tag" dialog with its "is_share_by_link" argument. The patch
finds that method by those strings and sets the share limit (the second getter's result, before the
selection is counted) to the largest number. The separate check on the share request's size (256 KB)
is left as it is, because passing more makes Android refuse the share.

## Google Photos: Select all in albums

Adds **Select all** to an album's ⋮ menu, under "Select photos". It starts selection mode and selects
every photo and video in the album, ready to share, add to another album, download or delete.

Things to know:

- The selection fills in over a moment in big albums, while Photos loads the album's items.
- Sharing more than 200 items needs [Remove share limit](#google-photos-remove-share-limit) too.
- If an album screen can't select everything at once, the item starts selection mode like "Select
  photos".

#### How it works

The album menu items are an enum (SAVE_PHOTOS, SELECT, PLAY_HIGHLIGHTS, ...). The patch adds an item
after SELECT in the method that builds the menu, built with the same menu item builder and Photos' own
"Select all" text (`photos_mapexplore_ui_select_all`, so it is translated). When it is tapped, the tap
handler runs SELECT's handling (selection mode), then asks the selection helper that selects a whole
collection (the one the map's "Select all" uses, recognised by its
`...selection.ExtraCollectionPreselected` key, looked up optionally) to select the album's collection.
Everything is found by strings and code shape rather than obfuscated names.

## Debug log

A troubleshooting file to send when something doesn't work.

**How to use it:** turn on Settings > General > **Debug log**. A message shows the file's name. Then
close the camera completely (swipe it away from recent apps), open it again, and do what goes wrong.
The file is in your Downloads, in the **PixelCameraPatches** folder, named
`pixel-camera-debug-<date>-<time>.txt`; share it from the Files app. Turn the switch off when you're
done: while it is on, each camera start writes a new file.

What the file holds:

- **Phone and app:** model, Android version and security patch, build, language, Pixel Camera's package
  and version.
- **Patches:** the screens and services the patches added to the app (which patches are in), and which
  patch features are switched on.
- **Permissions:** camera, microphone, location, photos, notifications, Bluetooth.
- **Settings:** every setting of the camera and of the patches.
- **Speech recognition:** what the phone offers, the voice input screens and recognition services, and
  the voice control log so far.
- **Cameras:** each camera and lens: front or back, closest focus, focal lengths, zoom range, hardware
  level.
- **The live log:** everything the camera app logs while it runs (every patch's lines, the app's own
  lines, errors and crashes), until the camera is closed or the switch is turned off. A file stops at
  40 MB.

The file stays on the phone; nothing is sent anywhere. It holds no photos, but the settings list may
include things like a photo stamp name.

#### How it works

A startup provider starts the extension (`debug.DebugLog`) when the camera app starts. If the switch is
on, it creates the file through `MediaStore.Downloads` (no storage permission needed), writes the report,
then runs `logcat --pid=<the camera's process>` and copies its output into the file. A crash handler
adds the stack trace of a crash before the app closes. Turning the switch off stops the log and closes
the file.

## How the patches work together

- **Photo stamp and Save photos to a folder:** the photo is stamped first, then moved. Save photos to a
  folder waits for the stamp, for at most 90 seconds after the photo was taken.
- **Burst and AutoSnap photos** are photos of the app too: Photo stamp stamps them and Save photos to a
  folder moves them. Stamping is one photo at a time, so after a long burst it takes a while.
- **Photo stamp and Save photos to a folder only work while Pixel Camera is running**, because they
  watch for new photos from inside the app. A photo taken just before the camera is closed is handled
  the next time the camera opens (Save photos to a folder) or may stay unstamped (Photo stamp).
- **Focus magnifier, Manual focus in video and Focus distance readout** can be used together: drag the
  video focus slider, read the distance at the top, and check sharpness in the magnifier.
- **Voice control** works with every other patch: "focus 2 metres" overrides Manual focus in video and the
  focus presets until "auto focus"; its sliders are the Quick access panel's, as with the Bluetooth remote.
- **Bluetooth remote** needs no other patch, but is most useful with *Three quick access controls per
  side* and the ported *Viewfinder Quick Access Controls*.
- **Ported patches that replace whole classes** (10x zoom, Quick Access, Portrait): this repository's
  patches that edit those classes make their edits in Morphe's finalize step, after every patch has
  run, so they work in any combination.

## Troubleshooting

| Problem | What to do |
|---|---|
| Something doesn't work and you want to report it | Patch with *Debug log*, turn it on in Settings > General, restart the camera, repeat the problem, and send the file from Download/PixelCameraPatches. |
| Patching fails with "Could not find the General settings category" or another "Could not find …" | Make sure the APK is version `11.1.040.982810059.19` and the bundle is up to date. If it still fails, note which patch and message it shows. |
| Patches show up twice, or patching fails in Camera Looks | Remove the Akshayykadam/Pixel-Camera bundle; its patches are already in this one. |
| The third quick access slot doesn't show | Choose the ported *Viewfinder Quick Access Controls* patch as well, which unlocks the slot editor on Pixels before the Pixel 11. |
| The save and erase buttons don't show | Open the Quick access panel; they show only while it is open. Check Settings > Quick access controls > Save and erase buttons. |
| The magnifier says "Can't read the preview (3)" or another code | The preview frames couldn't be read. Note the whole message, including any text after the number. |
| The magnifier shows the wrong spot, or is turned | Note which way it is off (shifted, turned or mirrored). |
| Burst or AutoSnap says "Camera unavailable" | Close and reopen it. Another app may be using the camera. |
| AutoSnap doesn't shoot | Hold steady at the sharpest point; the picture must stop changing for a moment. In manual focus, the sharpness must have risen, so start a little out of focus. Try "relaxed" in the settings. |
| AutoSnap shoots too early | Choose "strict" in the settings. |
| A bound Bluetooth button does nothing | Buttons work only with the camera screen open. Check the remote is on in Settings > General > Bluetooth remote, and bind the button again if the device was replaced. |
| Tapping 2× or 5× does nothing | Choose *Zoom buttons work in every mode* when you patch (needed with *10x Viewfinder Quick Zoom*). |
| The thumbnail still opens Google Photos | Check Settings > General > Gallery app. Google Photos always opens while the phone is locked, and for files the chosen app can't open. |
| The mic shows "Speech recognition error 5" or another number | When no recogniser works in the viewfinder, the mic switches to Android's voice input screen ("Speak now") over the camera, and keeps using it. Settings > General > Voice control > **Listen** switches back. Settings > General > Voice control > **Test and log** shows each try without adb; **Copy log** copies it. |
| The mic says offline speech isn't downloaded | Tap **Download offline speech** in Settings > General > Voice control, or add your language in Android Settings > "On-device recognition". |
| A voice command says "not found on screen" | Say the button's name as shown (or as TalkBack reads it). `adb logcat -s MorpheVoice` lists the names on screen after a miss. |
| Voice commands don't work while recording | The video is using the microphone; stop recording with the shutter. |
| Photos aren't stamped | Check the switch, and that a name or date format is set (the preview says when there's nothing to stamp). Only JPEG photos taken while the camera is running are stamped. |

Log lines are tagged `MorpheCamera`, `MorpheMagnifier`, `MorpheBurst`, `MorpheAutoSnap`,
`MorphePhotoStamp`, `MorpheSaveToFolder`, `MorpheGallery`, `MorpheQuickAccess`, `MorpheBluetoothRemote`, `MorpheVoice`, `MorpheDebugLog` and
`MorpheSettings` (`adb logcat -s <tag>`).

## Patches ported from Akshayykadam/Pixel-Camera

These 13 patches come from the Morphe patches of
[Akshayykadam/Pixel-Camera](https://github.com/Akshayykadam/Pixel-Camera) (GPLv3, by Akshay
Kadam), at upstream commit `c8aadb6` (December 2026). That is the v1.1.4 patch set plus the fixes
made upstream after the v1.1.4 release, such as preserving the Look chosen at capture, the stock
60 fps video session on the Pixel 10, the 60 fps fallback, smoother video zoom, faster selfie
shutter and Android 16 support.

They work only on Pixel Camera **11.1.040.982810059.19**: they name the app's obfuscated classes
directly and replace some whole classes. Remove the Akshayykadam/Pixel-Camera bundle from Morphe
before using this one, or every patch below would be applied twice.

| Patch | What it does |
|---|---|
| Camera Looks Backport | The 10 Pixel 11 Camera Looks (four base styles, six creative presets), with live preview and the Look kept on the saved photo. |
| Viewfinder Quick Access Controls | Customisable left and right quick access slots, EV sliders, mode-aware sync. |
| 10x Viewfinder Quick Zoom | A 10x zoom button on Pro Pixels, 1x focal length cycling and focal length memory. |
| Permanent Portrait Mode Fix | Monocular depth portrait processing on all cameras (fixes total blur on the front camera and flat rear portraits). |
| Pixel 10 Photo Saving Fix | Fixes 12 MP photos not saving on the Pixel 10 (flare removal, Eclipse AE, binned RAW sizes). |
| Pixel Camera Creator Suite | Teleprompter, audio level meter and framing guides. |
| Pro Manual Controls | Manual focus with focus peaking, shutter speed and ISO. |
| Pro Image Quality & Denoise Tuning | JPEG quality and noise reduction settings, and photo timestamp settings. |
| Max Display Brightness | Full screen brightness in the viewfinder, with a setting. |
| 4K 60 FPS 10-bit HDR & Log Video | 10-bit HDR and Log video where supported; the stock video session on the Pixel 10. |
| AV1 Video Hardware Encoding | AV1 recording on supported phones, with HEVC for 10-bit HDR. |
| Seamless Video Lens Switching & Zoom Smoothing | Smoother video zoom button transitions. |
| Pixel Camera Clone (Non-Root) | Installs as `com.google.android.GoogleCamera.morphe`, next to the stock camera. |

Upstream's documentation, research and issue tracker are in its repository.

### Changes from upstream

- **Camera Looks Backport failed to patch.** Since upstream commit `07e6835`, the hook that adds
  the Look to each frame's metadata was also used for the frame listener (`jii.is`). It was
  written for the still capture method: it reads the shot request from `v2` and needs registers
  v0–v15. In `jii.is` the first vector is in `v25`, so the patch stopped with "Check failed" on
  stock 11.1, and every patch that depends on Camera Looks failed with it. The frame listener now
  gets the v1.1.4 version of the hook, which works with any register.
- **Whole-class replacement** (10x zoom, Quick Access, Portrait) used reflection into Morphe
  patcher 1.8 internals and did nothing, without an error, when that failed. It now uses the
  public patcher API and fails the patch if a class is missing. It also no longer leaves separate
  copies of each method in the class's method lists, so patches that edit a replaced class
  afterwards keep their changes.
- **Runtime code merged once.** Upstream merged `TomteInitHelper.dex` once per selected patch.
  It is now merged by one shared patch.
- **Version locked** to 11.1.040.982810059.19 in Morphe, so Morphe doesn't offer the patches for
  other versions.
- **Working with this repository's patches.** "Quick access save and erase buttons" and "Focal
  length cycling" edit classes that "Viewfinder Quick Access Controls" and "10x Viewfinder Quick
  Zoom" replace. Morphe runs patches in name order, so the replacement could undo the edit. Those
  two patches now make their edits in Morphe's finalize step, after every patch has run.
- **Zoom button taps.** "10x Viewfinder Quick Zoom" sends taps to 1.0× when Manual lens selection is
  on, or in modes whose zoom buttons start at 1× with three stops. That code is unchanged here;
  this repository's *Zoom buttons work in every mode* patch skips it.

### What is bundled

Upstream's prebuilt runtime code is bundled as is, in `patches/src/main/resources/kadam/`:
`TomteInitHelper.dex` (the `com.google.android.patch.cameralooks` helpers; sources in upstream's
`smali_patches` and `java_patches`) and the replacement classes in `PortraitControllers.dex`,
`QuickAccessControllers.dex` and `ZoomControllers.dex`. `TomteInitHelper.dex` contains ProPatcher's
native library (source in upstream's `jni/propatcher`), which it unpacks into the app's private
code cache and loads. Its only network use is downloading Google's Camera Looks sample images from
`www.gstatic.com`.

## Building

Requires JDK 17+ and an Android SDK with platform 35 or newer, for the Google Photos extension: set
`ANDROID_HOME`, or `sdk.dir` in `local.properties`. (The Pixel Camera extension doesn't need it; it
is compiled against stubs in `extension/stubs`.)

```sh
./gradlew :patches:buildAndroid
```

The patch bundle is written to `patches/build/libs/patches-<version>.mpp`. Load it in Morphe
Manager or Morphe Desktop as a local patch source. Use `buildAndroid`, not `build`: only
`buildAndroid` adds the `classes.dex` that Morphe Manager needs to load the bundle on a phone.

## Releases

GitHub Actions ([`build-and-release.yml`](.github/workflows/build-and-release.yml)) builds every
push and pull request and uploads the bundle as a workflow artifact. Every push to `main` also
publishes a [release](https://github.com/MethOS-32bit/GooglepixelCamerapatches/releases) with:

- `patches-<version>.mpp`, the patch bundle
- `patches-bundle.json`, which points Morphe Manager at that bundle

To get updates in Morphe Manager, add this as a patch source. This only works while the repository
is public, because Morphe Manager downloads without a GitHub login:

```
https://github.com/MethOS-32bit/GooglepixelCamerapatches/releases/latest/download/patches-bundle.json
```

Release versions are `<major>.<minor>.<build number>`. Major and minor come from `version` in
`gradle.properties`; bump them there to start a new series. Pushes that only change Markdown files
are not built.

### 12 MP when zoomed in

With 50 MP selected, zooming to 5× or more (the telephoto camera, where 50 MP shots can fail on
Pixel 10 Pro XL) switches the camera's resolution to 12 MP, and zooming back below 4.5× switches it
back to 50 MP; a short message says so. Picking 50 MP yourself while zoomed in is kept until you zoom
out. Settings > General > 12 MP when zoomed in turns it off.

### Fix 50 MP crash

50 MP shots on Pixel 10 Pro XL crashed the camera: during the multi-frame capture a RAW stream
delivered a second image for a frame that already had one ("a non-null image was already set for
frame"), which the camera treats as fatal. This patch closes the extra image and carries on.

### Pixel 10 12 MP saving fix switch

*Pixel 10 Photo Saving Fix* (from Akshayykadam's patches) turns off four camera features so 12 MP photos
save on Pixel 10: Flare removal (ceftazidime), Eclipse exposure, decepticon and milk. With them off,
50 MP shots can crash the camera ("non-null image was already set for frame"). The patch now adds
**Settings > General > Pixel 10 12 MP saving fix** (on by default): turn it off to leave those four
features as Google set them, then restart the camera. (On Pixel 10 Pro XL, Eclipse then fails for lack
of its model file, so leave the switch on there.)

## License

GPLv3. See [LICENSE](LICENSE).

The patches in `patches/src/main/kotlin/app/methos/pixelcamera/kadam/` and the files in
`patches/src/main/resources/kadam/` are from
[Akshayykadam/Pixel-Camera](https://github.com/Akshayykadam/Pixel-Camera), Copyright Akshay
Kadam, GPLv3, with the changes listed in
[Changes from upstream](#changes-from-upstream).

The patches in `patches/src/main/kotlin/app/morphe/`, the files in `patches/src/main/resources/app/morphe/`,
`patches/stub/` and `photos-extension/` are from
[MGP Patch](https://github.com/Akash-Sriram/morphe-google-photos), Copyright Akash Sriram, GPL-3.0 with
the additional terms of GPL section 7 that the Morphe project uses (see [NOTICE](NOTICE)), with the
changes listed in [Changes from MGP Patch](#changes-from-mgp-patch).
