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

## Building

Requires JDK 17+.

```sh
./gradlew :patches:build
```

The patch bundle is written to `patches/build/libs/patches-<version>.mpp`. Load it in Morphe
Manager or Morphe Desktop as a local patch source.

## License

GPLv3. See [LICENSE](LICENSE).

A prebuilt bundle is in [`dist/`](dist/).
