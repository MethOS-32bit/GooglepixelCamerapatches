# Google Pixel Camera Patches

[Morphe](https://github.com/MorpheApp) patches for Google Pixel Camera (`com.google.android.GoogleCamera`).

## Patches

### Three quick access controls per side

Pixel Camera hard-codes **two** Quick access control slots per side of the viewfinder
(`LEFT_1`, `LEFT_2`, `RIGHT_1`, `RIGHT_2`). Display size does not change that number.
This patch adds a third slot per side, so you can pin **3 controls on the left and 3 on the
right**. It is meant for the standard display size on a Pixel 10 Pro XL.

| | |
|---|---|
| Package | `com.google.android.GoogleCamera` |
| Verified version | `11.1.040.982810059.19` |
| Other versions | Experimental. Targets are found by strings and code shape, not obfuscated names. |

**How to use it:** after patching, open **Settings → Quick access controls**. The Left and Right
sections each show a third slot. Drag a control from *Available* into it.

**Requirements:** Quick access control customization (the Left / Right slot editor) must already
be available. Stock Pixel Camera only shows it on Pixel 11. On older Pixels another patch must
unlock it first.

#### What it changes

| Part | Stock | Patched |
|---|---|---|
| Slot enum | `LEFT_1, LEFT_2, RIGHT_1, RIGHT_2, AVAILABLE` | adds `LEFT_3`, `RIGHT_3` |
| Preferences | `pref_quick_access_slot_{left,right}_{1,2}_id` | adds `pref_quick_access_slot_left_3_id`, `pref_quick_access_slot_right_3_id` |
| Slot → preference map (loads and saves the settings) | 4 entries | 6 entries |
| Settings screen slot lists | `[LEFT_1, LEFT_2]`, `[RIGHT_1, RIGHT_2]` | the third slot added to each list |
| Viewfinder controller | reads 2 preferences per side | also reads the third preference |

The viewfinder layout needs no change. It already sizes each control as
`min(160dp, (available height − gaps) / count × 0.85)` and centers the column, so three
controls per side fit at the standard display size.

New slots start empty, so your current assignments stay as they are.

### Quick access save and erase buttons

Adds a **Save and erase buttons** switch to **Settings → Quick access controls**, right under the
main switch. It is on by default. When it is on and the Quick access panel is open:

- An **erase** (trash can) button sits at the bottom-left of the panel.
- A **save** (floppy disk) button sits at the bottom-right.

| Button | What it does |
|---|---|
| Save | Stores the current position of every control on the panel. This replaces any earlier save. |
| Erase | Deletes the saved positions. It does not move the controls. |

Saved positions are applied the **first time the panel opens after the camera starts**. The
sliders show the restored positions. After that, your changes in the session are left alone
until you save again. A short message confirms each save or erase.

This works with two or three controls per side, and it works without the
*Three quick access controls per side* patch.

#### How it works

| Part | Change |
|---|---|
| Quick access controller | Implements `QuickAccessHost` from the extension, to read and set slider positions (as a finished drag). |
| Panel build | Tells the extension when the panel is built and when each control is bound to it, before its slider reads the position. |
| Panel hide | Tells the extension when the panel hides, so the buttons hide too. |
| Settings screen | Adds a switch row using the app's own switch composable, backed by a Compose `MutableState` so it updates when tapped. |

The buttons, icons and storage are in the extension (`extension/src`, shared by all patches). It is plain Java compiled
against small Android API stubs (`extension/stubs`) and dexed with D8 during the build, so no
Android SDK is needed.

### 1x focal length cycling

Tapping the 1× zoom button again while on the main camera steps through three framings:

| Tap | Zoom | Framing |
|---|---|---|
| from another lens (0.5×, 2×, 5×, …) | 1.0× | 24 mm |
| 1× again | 1.2× | 28 mm |
| 1× again | 1.5× | 35 mm |
| 1× again | 1.0× | 24 mm |

It is on whenever the patch is applied; there is no settings switch. To turn it off, patch again
without it.

It replaces the "1x Focal Length Cycling" setting of the "10x Viewfinder Quick Zoom" patch (see
[Patches ported from Akshayykadam/Pixel-Camera](#patches-ported-from-akshayykadampixel-camera)).
This patch does not read that setting, and works when both are applied: that patch replaces the
zoom button class this one edits, so this one makes its edit in Morphe's finalize step, after
every patch has run.

#### How it works

When a zoom button is tapped, the viewfinder's zoom controller compares the button's zoom value
with the current zoom and, if they differ, animates to it with the method that logs `zoomTo`. The
patch finds that comparison by its shape (a zoom stop read from a `List`, `(Float, float) → boolean`,
then the `zoomTo` animation) and passes the tapped value through a small added method first.

That method changes only taps on the 1× button. The comparison is replaced in place, so branches
that jump straight to it still run the new code.

### Save photos to a folder

Adds **Save photos to a folder** to Settings > General, right after Storage. It opens a small
screen with:

| Control | What it does |
|---|---|
| Move new photos to the folder | When on, every new photo is moved to the chosen folder and removed from the phone. |
| Choose folder | Opens the system folder picker. Pick a folder on a USB drive, SD card or cloud storage. Make or pick a folder inside the drive; Android doesn't allow choosing the top level of a drive. |

Turning the switch on without a folder opens the picker first.

How it works:

- Pixel Camera still writes each photo to the phone first.
- The extension watches the photo library while the camera runs. When a new photo from the camera
  is finished and hasn't changed for 4 seconds, it is copied to the folder. The copy's size is
  checked, then the phone copy is deleted.
- Only photos taken after the switch was turned on are moved. Videos are not moved.
- If the folder can't be reached (for example, the USB drive is unplugged), photos stay on the phone,
  and a message says so once. They are moved the next time the camera is open and the folder is
  available.
- After a photo is moved, the camera's thumbnail can't open it any more. Open it from the folder
  instead.

No app code is changed. The patch adds the settings row to `camera_gm3_preferences.xml` and
`camera_preferences.xml`. It also adds the settings screen and a startup content provider to the
manifest; the provider serves no data and only starts the watcher when the camera starts.

### Manual focus in video

Adds a focus slider to the right edge of the viewfinder in every video mode (Video, Cinematic,
Slow motion, Time lapse, Night Sight video, Pan), before and during recording.

| Control | What it does |
|---|---|
| Label at the top | Shows `AF`, or the focus distance in manual focus (`∞`, `2.5m`, `30cm`). Tap it to switch between auto and manual focus. |
| Track | Drag to focus: the top is the closest distance the lens can focus, the bottom is infinity. Dragging switches to manual focus. |

Each video mode starts in auto focus.

How it works:

- Every `CameraDevice.createCaptureRequest`, `CaptureRequest.Builder.build` and
  `CameraCaptureSession.setRepeatingRequest` call in the app goes through the shared camera hooks
  (`CameraRequests`), which make the same call.
- In auto focus nothing is changed: the requests go to the camera exactly as the app made them.
- While manual focus is on in a video mode, the extension (`VideoFocus`) sets `CONTROL_AF_MODE` to
  off and `LENS_FOCUS_DISTANCE` to the slider's distance. The distance is scaled to the camera's
  `LENS_INFO_MINIMUM_FOCUS_DISTANCE`.
- When the slider moves, the current preview/recording request is rebuilt and set as the repeating
  request again, so focus changes straight away, including while recording.
  - The app's capture callback only knows its own request objects, so the new request reports
    through a wrapper. It passes each frame on with the app's original request, and hides the ends
    of the sequences it replaced.
- The mode switcher reports each mode it switches to. The method is found in the class that logs
  `CameraModeController not ready; cannot perform supermode switch.` It is found even when another
  patch, such as Camera Looks Backport, has added its own call to that method.
- Photo modes are not changed: there, requests go straight to the camera as before.
- Log lines are tagged `MorpheCamera`.

### Focus distance readout

Adds a **Show focus distance** switch to Settings > General (off by default). When it is on, the
distance the lens is focusing at is shown in meters at the top of the viewfinder while you focus by
hand (`0.45 m`, `1.25 m`, `12.5 m`, `∞`). It fades out 1.5 seconds after the last change.

It works with any manual focus that sets the distance on the camera's preview/recording requests,
such as the slider from **Manual focus in video**.

How it works:

- The shared camera hooks pass each new preview/recording request to the extension
  (`FocusReadout`), including the ones re-issued by **Manual focus in video**.
- When `CONTROL_AF_MODE` is off and `LENS_FOCUS_DISTANCE` changes, the distance is shown. The
  request gives diopters, so the distance in meters is 1 / diopters.
- The switch is read from the app's settings each time the camera comes back to the screen.

### Focus options in all photo modes

Shows Night Sight's **Focus** setting (Auto, Near, Far) in the settings sheet of every photo mode:
Photo, Portrait, Night Sight, Action Pan, Panorama, and photos taken for other apps.

| Setting | Focus |
|---|---|
| Auto | The camera's auto focus, as usual |
| Near | Fixed at 0.5 m (people close by) |
| Far | Fixed at 1 m and beyond (landscapes) |

The app resets the setting to Auto when you leave Night Sight.

How it works:

- The Focus setting is shown when a predicate says the mode is Night Sight (`mode.equals(NIGHT_SIGHT)`,
  after checks on the camera). That call is replaced with `FocusPresets.showFocusOption`, which
  accepts every photo mode. The call is found by the camera checks (`E()` and `B()`) just before it.
- The app keeps the setting per camera in `pref_af_mode_back` and `pref_af_mode_front`, and only
  Night Sight applies it. In the other photo modes the extension (`FocusPresets`) applies it
  through the shared camera hooks, with the distances the app uses for Night Sight: 2 diopters for
  near and 1 for far on the back camera.

### Replace Camera Coach with focus button

Requires **Focus options in all photo modes**. Adds a **Focus button instead of Camera Coach**
switch to Settings > General (off by default). When it is on, the Camera Coach button at the top of
the viewfinder becomes a focus button in photo modes: tap it to go Auto → Near → Far → Auto. It
shows the same icons as the Focus setting, and changes the same setting.

How it works:

- The Camera Coach button (the view with id `gemini_icon`) is a FrameLayout. The focus button is
  added inside it and the Coach icon is hidden, so the focus button sits where Coach was and Coach
  can't be opened. A layout listener keeps the Coach icon hidden when the app shows it again.
- If there is no Coach button (for example, Camera Coach is turned off), the focus button is shown
  at the top right of the viewfinder instead.

### Burst camera

Pixel Camera 11 has no burst mode (holding the shutter records video), so this patch adds a
separate burst camera screen inside Pixel Camera. Open it by tapping **Burst** in the mode bar (it
is at the end of the photo modes, after Photo, Night Sight, Panorama and the others), or from
Settings > General > **Burst camera**, which also holds its settings. Swiping the mode bar doesn't
stop on Burst; tap it to open the burst camera.

Hold the shutter to shoot and let go to stop (or switch to tap to start and stop). Settings:

- **Speed**: as fast as the sensor allows, or 30, 20, 15, 10, 5, 2 or 1 photos per second.
- **Limit**: 50, 100, 200, 500 or 1000 photos per burst, or no limit.
- **Resolution**: highest, 12, 8, 5 or 2 MP. Smaller photos allow faster bursts.
- **JPEG quality**: 100, 95, 90, 85 or 75.
- **Processing**: fast (preview pipeline, fastest) or high quality (still capture pipeline).
- **Focus**: continuous, or lock at the start of the burst.
- **Exposure**: auto, or lock exposure and white balance at the start of the burst.
- **Shutter**: hold, or tap to start and stop.
- **Sound**: off or on.
- **Folder**: a new `DCIM/Burst/BURST_<time>` folder per burst, or `DCIM/Camera`.
- **Burst in the mode bar**: show or hide it (takes effect the next time the camera opens).

Photos are encoded by the camera hardware and saved on background threads. If saving falls
behind and the memory buffer fills, frames are skipped rather than slowing the shutter. The burst
camera uses its own Camera2 session, so Pixel Camera's HDR+ processing, Looks and other effects
are not applied to burst photos.

### AutoSnap

A camera that waits for perfect focus. Open it by tapping **AutoSnap** in the mode bar (at the end of
the photo modes, like Burst), or from Settings > General > **AutoSnap camera**, which also holds its
settings.

It works like a normal camera with two differences:

- **The focus magnifier is always on.** It shows the area under it up close (2× to 10×) and can't be
  turned off. Drag it, or tap the viewfinder, to put it on your subject. Its ring turns green when
  that area is in focus.
- **The shutter waits for focus.** With **Auto shoot** on (the default), pressing the shutter arms it
  (the ring turns yellow). The photo is taken by itself the moment the area in the magnifier is at
  its sharpest. Press the shutter again to stop waiting. With Auto shoot off, the shutter takes the
  photo straight away. Switch it with the **AUTO SHOOT** chip under the viewfinder or in the settings.

Focus:

- **Auto focus** (default): the camera focuses where the magnifier is (tap the magnifier to focus
  again). AutoSnap shoots once the camera reports it is focused, the picture in the magnifier is
  steady, and it is as sharp as it has been since you pressed the shutter.
- **Manual focus**: a slider from ∞ to the closest the lens can focus, with the distance shown. Turn it
  until the subject is sharp and stop there. AutoSnap shoots once the sharpness has clearly risen
  (since you pressed the shutter, or in the seconds just before) and has held steady at its best. If
  you overshoot and come back, it still waits for the best point. A subject that stays equally
  blurry is never shot. This also works when focusing by moving the phone closer or further away.

Settings: Auto shoot, focus mode, how strict auto shoot is (strict, normal or relaxed; relaxed can
shoot a little before the very sharpest point), magnification, magnifier size, how long to wait
before giving up (15 s, 30 s, 1 min or never), JPEG quality, shutter sound, and whether AutoSnap shows
in the mode bar.

How it works:

- AutoSnap runs its own camera session with three streams: the viewfinder, frames at viewfinder
  resolution for the magnifier and the sharpness measurement, and full-size JPEG photos.
- The sharpness of the area under the magnifier is measured on every frame: the mean squared change
  in brightness between neighbouring pixels, divided by how much the brightness varies. It rises as
  edges get crisper, and depends little on exposure or on how much contrast the subject has.
- Photos are saved to `DCIM/Camera` as `AUTOSNAP_<time>_0001.jpg`. Photo stamp and Save photos to a
  folder apply to them too.
- Like the burst camera, AutoSnap uses its own Camera2 session, so Pixel Camera's HDR+ processing,
  Looks and other effects are not applied to its photos.

### Bluetooth remote for quick access controls

Control the viewfinder's Quick access controls from buttons on a paired Bluetooth device: a media
remote, keyboard, game controller or shutter remote. Bind the buttons in Settings > General >
**Bluetooth remote**: tap **Set button** next to an action, then press the button on the device.

| Action | What it does |
|---|---|
| Open or close quick access controls | Opens the panel, or closes it. |
| Select next / previous control | Moves the selection across the controls on the panel, left side first. |
| Increase / decrease selected control | Moves the selected control's slider by the step size. Holding the button repeats. |

- Any action opens the panel when it is closed; that press only opens it.
- A label at the top of the viewfinder shows the selected control and its position, for example
  `Brightness 62% (2 of 6)`.
- **Step size**: 1, 2, 5, 10 or 20% of the slider per press.
- **Keep the panel open for**: 10 seconds, 30 seconds, 1 minute or 5 minutes after the remote
  opens it.
- A binding is tied to the device it was made with, and still works after the device reconnects.
  Buttons work only while the camera screen is open. A bound button no longer does what it did
  before in the camera; for example, a bound volume button no longer takes a photo.
- A switch at the top turns the remote off without clearing the bindings.

This patch includes **Quick access save and erase buttons**, whose hooks it uses to read and move
the controls; the save and erase buttons can still be turned off in Settings > Quick access
controls. In some modes and while recording, Pixel Camera keeps the panel closed, and the label
says so.

#### How it works

| Part | Change |
|---|---|
| Key events | The camera activity's `dispatchKeyEvent` (a final AndroidX method in its superclass chain) asks the extension first; bound buttons are handled and not passed on. |
| Quick access controller | Reports itself to the extension when created, and implements `QuickAccessPanel`: open through the controller's own "show for a time" method, close through its hide method. |
| Settings | A General row opens the extension's Bluetooth remote screen. |

### Focus magnifier

Turn it on with the **Focus magnifier** switch in Settings > General, or with the magnifier button
at the top right of the viewfinder. A round magnifier appears over the middle of the viewfinder and
shows the area under its centre up close, to check whether it is in focus.

- **Viewfinder button**: tap it to turn the magnifier on or off (it turns blue while the magnifier
  is on). Long-press it to open the magnifier settings. The button and the Settings switch are the
  same setting, so they always agree.
- **Drag** the magnifier to check another spot. It stays where you leave it, also the next time
  the camera opens.
- **Tap** the magnifier to focus at its centre (the small crosshair).

Settings > General > **Focus magnifier settings**:

- **Show focus magnifier**: the same on/off switch.
- **Show button on the viewfinder**: hides the button if you only want the Settings switch.
- **Magnification**: 2×, 3×, 5× (default), 8× or 10×, shown at the bottom of the magnifier.
- **Size**: small, medium or large.
- **Move back to the middle** puts it back in the centre of the viewfinder.

Pixel Camera doesn't draw the preview into its viewfinder view: it posts each frame straight onto a
separate layer, so screen-copy methods such as `PixelCopy` find nothing to read. The patch adds one call at the start of
the method that posts those frames (`SurfaceControlBufferFlinger`), which hands each frame to the
magnifier while it is showing. The magnifier draws the part under it straight from the frame's
buffer, with no copying, undoing the frame's crop, rotation and scaling. It magnifies the preview,
so at high magnification it shows the preview's pixels rather than the full photo resolution; that
is enough to see whether the subject is sharp. If no frames arrive that way, it falls back to
`PixelCopy`. If it still can't read the preview, it says "Can't read the preview" with an error
code. Besides that call, the patch adds a startup provider, the settings screen and the two General
rows. The extension adds the viewfinder button.

### Photo stamp

Stamps your name and the date onto each photo, in the corner you choose. Turn it on with the
**Photo stamp** switch in Settings > General, and set it up in **Photo stamp settings**:

| Setting | Choices |
|---|---|
| Name | Any text. Leave it empty to stamp only the date. |
| Date format | `dd/MM/yyyy`, `MM/dd/yyyy`, `yyyy-MM-dd`, `d MMM yyyy`, `MMM d, yyyy`, `EEE d MMM yyyy`, `d MMMM yyyy`, `dd.MM.yy`, `'yy MM dd` (film camera style), or no date |
| Time | None, 24-hour, 12-hour, or 24-hour with seconds |
| Font | Sans serif, serif, monospace, condensed, light, typewriter, handwriting, casual, small caps; optionally bold |
| Size | Small, medium, large or extra large (scaled to the photo, so it looks the same at any resolution) |
| Colour | White, yellow, orange (film date), red or black, with a soft shadow |
| Position | Top left, top right, bottom left or bottom right (default) |

The settings screen shows a preview.

How it works:

- The extension watches the photo library while the camera runs. When a new JPEG from the camera
  has been finished and unchanged for 5 seconds, it draws the stamp on it and writes it back in
  place, at JPEG quality 95. The original EXIF data (camera, settings, location, orientation) is
  kept.
- The date is when the photo was taken, from its EXIF data.
- The stamp is drawn upright for the way the photo is shown, whichever way the phone was held.
- Only photos taken while the stamp is on are stamped. Older photos are never changed. The
  unstamped original is not kept.
- RAW (DNG) files are not stamped. A JPEG comment marks stamped photos, so a photo is never stamped
  twice. If the camera replaces a photo after processing, the new version is stamped.
- With **Save photos to a folder** also on, each photo is moved after it has been stamped.
- The camera's own thumbnail may show the photo without the stamp until it reloads.

No app code is changed. The patch adds a startup provider, the settings screen and the two General
rows.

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
- **Working with this repository's patches.** "Quick access save and erase buttons" and "1x focal
  length cycling" edit classes that "Viewfinder Quick Access Controls" and "10x Viewfinder Quick
  Zoom" replace. Morphe runs patches in name order, so the replacement could undo the edit. Those
  two patches now make their edits in Morphe's finalize step, after every patch has run.

### What is bundled

Upstream's prebuilt runtime code is bundled as is, in `patches/src/main/resources/kadam/`:
`TomteInitHelper.dex` (the `com.google.android.patch.cameralooks` helpers; sources in upstream's
`smali_patches` and `java_patches`) and the replacement classes in `PortraitControllers.dex`,
`QuickAccessControllers.dex` and `ZoomControllers.dex`. `TomteInitHelper.dex` contains ProPatcher's
native library (source in upstream's `jni/propatcher`), which it unpacks into the app's private
code cache and loads. Its only network use is downloading Google's Camera Looks sample images from
`www.gstatic.com`.

## Building

Requires JDK 17+. No Android SDK is needed.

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

## License

GPLv3. See [LICENSE](LICENSE).

The patches in `patches/src/main/kotlin/app/methos/pixelcamera/kadam/` and the files in
`patches/src/main/resources/kadam/` are from
[Akshayykadam/Pixel-Camera](https://github.com/Akshayykadam/Pixel-Camera), Copyright Akshay
Kadam, GPLv3, with the changes listed in
[Changes from upstream](#changes-from-upstream).
