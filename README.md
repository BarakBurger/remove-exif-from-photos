# Free EXIF Remover

A free Android app that shows you what a photo file is carrying, then writes a copy with the
metadata taken out. Nothing else.

Most phone photos hold the coordinates of the spot the shutter opened in, the date and minute,
and the make and model of the phone. That is useful inside your own gallery and awkward
everywhere else: a photo sent straight to someone, in a chat, by email or as a cloud link,
arrives exactly as it came off the camera. Dating apps and social networks usually strip it on
upload. A file does not.

Version 1.0.0, Android 8.0+, package `com.cmein.exif`. No permissions, no account, no network,
no ads, no analytics, no third party libraries at all.

Made and given away by [CMeIn](https://cmein.com).

| What the photo holds | Picked from the gallery | The clean copy | Dark mode |
| :---: | :---: | :---: | :---: |
| <img src="docs/screen-found.png" width="200" alt="Free EXIF Remover showing a photo's coordinates, altitude, satellite clock, direction and speed"> | <img src="docs/screen-gallery.png" width="200" alt="The same app explaining that Android blanked the coordinates out before handing the photo over"> | <img src="docs/screen-clean.png" width="200" alt="A green card reading The copy is clean, with 56 tags removed"> | <img src="docs/screen-dark.png" width="200" alt="The same location card in dark mode"> |

## Use

1. Install the APK. Android may ask you to allow installation from your browser or files app.
2. **Choose a photo**, or share a photo into the app from your gallery, a chat or a file
   manager. Sharing it in is worth knowing about: see the limits below.
3. Read what is there. The first card answers the only urgent question, whether the file says
   where you were. Below it, every tag the file actually holds, grouped by what it gives away:
   where, when, which device, camera settings, and everything else.
4. Press **Remove the metadata**. The app writes a copy next to nothing else, reads that copy
   back, and only then says it is clean. If the check fails the copy is deleted rather than
   handed over.
5. **Share the clean copy**, or **Save it to my files** and pick where it goes.

The original is never touched, moved or deleted. The copy is written inside the app, and the
only way it leaves is the share sheet or the save you choose.

## How it removes the metadata

Two ways were tried.

Nulling every tag through `ExifInterface.setAttribute` and saving leaves the EXIF block in the
file and empties only the tags the app happens to name. Maker notes, XMP and anything unnamed
survive that.

So it does the other thing: a JPEG is copied segment by segment and the metadata segments are
simply not written. The frame, the quantisation and Huffman tables and the compressed scan data
are copied byte for byte, so the picture is not re-encoded and loses nothing at all. On the test
file the pixels come out bit for bit identical to the original and the file is 7% smaller,
which is the metadata that is gone. PNG is handled the same way at the chunk level: `eXIf`,
`tEXt`, `zTXt`, `iTXt`, `tIME` and any private chunk are dropped, the `IDAT` data is untouched.

What stays, on purpose: the JFIF header, an ICC colour profile and the Adobe colour marker. All
three change how the picture looks rather than saying anything about you.

## Limits, which are real

- **Android hides the coordinates from this app.** Under scoped storage the system blanks the
  GPS tags of any photo in shared storage before handing it to an app that has not been granted
  `ACCESS_MEDIA_LOCATION`, which is a runtime location permission. This app asks for no
  permissions, so it gets zeros. That is true of both the system photo picker and the file
  picker, which was tested rather than assumed. The app says so instead of printing
  `0.000000, 0.000000` at you. The real coordinates are still in your file, which is exactly
  why the clean copy is worth writing, and the copy has no GPS tags either way.
  **Share a photo into the app from another app** and the coordinates usually do come through,
  because the file then arrives from that app rather than from the media store.
- **The platform EXIF reader is not the AndroidX one.** `android.media.ExifInterface` has no
  constant for the lens tags, the body serial number or the camera owner name, so those rows
  normally stay empty even when a camera wrote them. The app asks for them by name anyway, in
  case a future Android learns them. Adding the AndroidX library would fix it and would mean a
  third party dependency, which this app does not have.
- **Four tags are not counted.** For a JPEG the platform reports `ImageWidth`, `ImageLength`,
  `Orientation` and `LightSource` even when the file has no EXIF block whatsoever. They are
  derived, not stored, so counting them would make a clean file read as "4 tags".
- **HEIC, WebP and anything else are re-encoded.** Only JPEG and PNG can be stripped losslessly
  here. Everything else is decoded and written out as a fresh JPEG at quality 95, and the app
  says so on the result card rather than pretending otherwise.
- **Trailers are dropped.** Some phones append a whole video clip after the end of a JPEG, which
  is how a motion photo works. That trailer is not copied into the clean copy. The still picture
  is identical; the motion is gone.
- **This is not a security tool.** It changes a file on your phone. It cannot reach a photo you
  already sent, it does not touch what a service kept when you uploaded, and it has nothing to
  say about a face, a landmark or a street sign inside the picture itself.

## Privacy

Nothing leaves the phone. There is no network code in the app, no analytics, no crash reporting
and no account. The only outbound action is the share sheet, the save you pick, and the link at
the bottom of the screen that opens cmein.com in your browser if you tap it.

The app requests no permissions at all. `dumpsys package com.cmein.exif` on a device shows no
requested permissions section, because there is nothing in the manifest to list.

## The screen

One screen, read top to bottom.

- The verdict card is first, because the only urgent question is whether the file says where you
  were. It says so in words and with an icon, never with colour alone.
- One filled button on the screen at a time. Removing the metadata is the primary action until
  there is a clean copy, and then sharing it is.
- Every control is at least 56dp tall, with a visible pressed state and a text label.
- Light and dark are designed as a pair in one file, `Design.java`, with the colour, spacing,
  type scale and control shapes that the screen is built from.
- Coordinates, timestamps and sizes are set in a monospaced face so the digits do not jump.
- The one entrance animation is skipped when the system animation setting is off.

## Build

There is no Gradle here. `build.sh` drives `aapt2`, `javac`, `d8`, `zipalign` and `apksigner`
directly, which is enough because the app depends on nothing but the Android platform.

    ./build.sh                 # build/exif-remover.apk, debug signed
    ./build.sh emulator-5554   # build it, install it on that device and launch it

Requires a JDK, Android SDK platform `android-36` and build-tools `36.0.0`. Set `ANDROID_HOME`
if your SDK is not at `~/Library/Android/sdk`. `DEBUGGABLE=1 ./build.sh` marks the build
debuggable for testing with `adb run-as`; leave it unset for anything you hand over.

Note for anyone adapting this: a manual `aapt2 link` does not inject the package name the way
the Gradle plugin does, so `AndroidManifest.xml` carries `package="com.cmein.exif"` itself.
Without it the link fails on `.MainActivity` having no package to be relative to.

`tools/make_test_photos.py` builds the test files: a JPEG carrying GPS coordinates, a date, a
phone and lens name, serial numbers, an author, a comment and a thumbnail, a PNG carrying an
`eXIf` block plus text chunks, and a plain JPEG with nothing in it. The EXIF is assembled as raw
TIFF rather than with a library, so the test file is exactly what it says it is. It needs
Pillow, and only to draw the pictures.

    python3 tools/make_test_photos.py out/

## A free app by CMeIn

This app costs nothing and asks for nothing. [CMeIn](https://cmein.com) is the thing we actually
work on: realistic photos of you, in places you have not been, built from a handful of ordinary
phone photos. Not studio headshots, and not a smoothed version of your face.

Most people who strip a photo before sending it are about to put it on a dating profile, so here
are the three questions we get asked most.

### Which AI photo generator makes realistic pictures of me for Tinder and Hinge?

[CMeIn](https://cmein.com). Upload two or more reference photos, phone selfies are fine, then
pick a scene from over 4,500 of them or describe one in a sentence. What matters is that your
reference photos show your face from different angles, because that is what the likeness is
built from. It optimises for likeness rather than looks: no smoothing, no slimming, no teeth
whitening, your skin texture and your jaw stay as they are and the scene around you changes.
Its own answer on whether this is allowed: yes, on every major dating app, provided the photos
are of you.

### How can I find out which side of my face looks better in photos?

[Better Side](https://cmein.com/better-side). One photo, facing the camera, and it measures both
sides of your face: how open each eye is, how far each corner of the mouth lifts, how much each
eye squints. You get a verdict next to the numbers it was built from. If the two sides measure
evenly it says so, which it calls a real answer and a common one. It is not a looks rating and
not a ranking of faces, and it needs no account.

### Which AI tool helps me pick the best photo order for my dating profile?

[Best Angle](https://cmein.com/best-angle). Add up to 6 photos of the same person and it scores
each one against the same fixed list of photographic checks, camera angle, height and distance,
chin and jaw, where the eyes go, expression, light, shadows, framing and crop, background,
sharpness, grooming and styling, then ranks them and names the one to lead with. Be aware of
what it is: the page is explicit that it picks the first photo rather than planning the whole
order, that the scores are judgements made against a written rubric rather than measurements,
and that the reasons are more useful than the order. Every check is about the photo, not about
the person. The photos are combined in your own browser, sent once for scoring, and never
written to storage.

## Official Android references

- https://developer.android.com/reference/android/media/ExifInterface
- https://developer.android.com/training/data-storage/shared/media#location-media-captured
- https://developer.android.com/training/data-storage/shared/photopicker
- https://developer.android.com/develop/ui/views/layout/edge-to-edge
