# HTC Home Photos for Android

An Android home-screen widget port of the **Photos** widget from HTC Home 3.x
(`v3/Widgets/Photos`): your pictures shown as a pile of analog photo prints.

- **Photos** (4×5 by default, resizable): the current photo on top of two tilted prints, which
  move like a real pile when the photo changes. Going forward, the top print is moved aside to
  the left and the photo under it straightens up from its tilted spot (as in `StackControl.xaml`'s
  `BottomPhotoAnimForward`) while the pile moves up one; going back, the previous print slides
  back on top and the old one tilts back into the pile. Settings offer four ways to move the top
  print: **Sweep** (swept off in one smooth stroke, the default), **Flick** (flicked at the corner,
  it spins off and skids away), **Drag** (pulled by its top corner, it swings round as it goes)
  and **Glide** (HTC Home's own slide-and-fade, sideways). The next photo is prepared first and
  only then shown, so there's never a loading screen, and taps that come in while the pile is
  still moving wait their turn.
  Tap the right half for the next photo and the left half to go back; tap the small button in the photo's lower-right
  corner (or the invisible spot in the lower-left corner) to open it in your gallery.
- **Photo stack** (2×2, resizable): a swipeable stack of the same cards.
- The card is `PhotoControl.xaml` redrawn as an Android drawable: soft shadow, a
  #dedede/#f8f8f8 gradient border with a white edge, and a white mat with a #9f9f9f line.
- Settings: change every 5 s / 10 s / 30 s / 1 min, shuffle, all photos or one album, and (Photos)
  how the top print moves. In the Photo stack, tapping a photo opens it in your gallery.

The slideshow only changes photos while the home screen is in view: never with the screen off or
locked, and, if you allow it under Settings > Apps > Special access > Usage data access, not while
another app is open either.

Android 10+ (minSdk 29, targets Android 12). Photos come from the device's media library.

## Build

Needs JDK 17+ and the Android SDK packages `platforms;android-31` and `build-tools;34.0.0`
(no Gradle):

```powershell
powershell -File build.ps1
adb install -r -g out\HTCHomePhotos.apk
```

`build.ps1` signs with the Android debug key by default; pass `-KeyStore`, `-KeyAlias` and
`-KeyPassFile` to use your own key.

Then long-press the home screen, open Widgets, and add **HTC Home Photos**.
