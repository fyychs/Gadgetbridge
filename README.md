# Gadgetbridge with working Ultrahuman Ring AIR support

This is a fork of [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge). It makes the Ultrahuman Ring AIR
usable on firmware 02.01 without the official app. Everything else is Gadgetbridge as it is upstream.

This fork is not affiliated with Gadgetbridge or with Ultrahuman. It is not a medical device.

## What it adds for the ring

- Syncs without error messages, and fetches only new records after a reconnect.
- Stores plausible values: SpO2, HRV, heart rate, skin temperature and steps.
- Measures the heart rate on demand and runs breathing sessions cleanly.
- Records heart scans: 60 seconds of raw PPG as a CSV file, with labels, also at night, and shares all of them as one ZIP.
- Estimates sleep from the ring's records.
- Switches the battery mode: turbo, chill, critical.
- Notices when the ring is not worn or no longer charging.
- Lets other apps read the heart rate or control the ring only after you allowed it.

It also changes five things outside the ring code, each as its own commit: no flicker on device cards during live heart
rate, a faster sleep overlay, a "24 hours" widget that copes with sparse samples, heart rate queries in the Intent API,
and an HRV status that compares nights with nights.

## Limits

- Tested with firmware 02.01.42.03 on hardware R1.62 only. Older firmware was not available for a test.
- No firmware updates. They still need the official app.
- Sleep is an estimate. Sleep and awake matched the official app in 96 % of the minutes of one night, the four sleep
  stages in 60 %.
- Heart scans are raw data with a rough pulse estimate. There is no rhythm analysis and no diagnosis.
- SpO2 values are what the ring reports. They were not checked against a medical oximeter.
- The ring keeps one connection. Use it with one phone at a time.
- The critical battery mode was not checked on the ring.

## How it was made

The code was written largely with a coding agent, Claude Code by Anthropic, and checked against the physical ring. The
protocol comes from Bluetooth logs of the ring, the log file and screens of the official app, and public notes. The
official app was not decompiled.

## Branches

- `main`: this fork, with this README.
- `ultrahuman-ring-air`: the same code without the README, as offered to Gadgetbridge.

## Build

There are no ready-made packages. Build it like Gadgetbridge:

```
./gradlew assembleMainlineDebug
```

The app has the same id as Gadgetbridge but another signature, so Android does not install it over an existing
Gadgetbridge. Export your data there first, then uninstall it, install this build and import the data.

## License

AGPLv3 or later, like Gadgetbridge.

The original README of Gadgetbridge follows. The downloads it links to are the original app and do not contain the
changes of this fork.

---

Gadgetbridge is hosted on [codeberg.org](https://codeberg.org/Freeyourgadget/Gadgetbridge/).


Gadgetbridge
============

Gadgetbridge is an Android application which will allow you to use your
Bluetooth gadgets (mostly wearables like smart watches, but many more) without the vendor's closed source application
and without the need to create an account and transmit any of your data to the
vendor's servers.

[Homepage](https://gadgetbridge.org) - [Blog](https://blog.freeyourgadget.org) - <a rel="me" href="https://social.anoxinon.de/@gadgetbridge">Mastodon</a>

[![Donate](https://liberapay.com/assets/widgets/donate.svg)](https://liberapay.com/Gadgetbridge/donate)


[![Translate](https://hosted.weblate.org/widgets/freeyourgadget/-/gadgetbridge/svg-badge.svg)](https://hosted.weblate.org/projects/freeyourgadget/gadgetbridge)

## Download

<a href="https://f-droid.org/app/nodomain.freeyourgadget.gadgetbridge">
    <img alt="Get it on F-Droid" src="https://gadgetbridge.org/assets/static/get-it-on-fdroid.png" height="60">
</a>

<a href="https://apt.izzysoft.de/fdroid/index/apk/nodomain.freeyourgadget.gadgetbridge">
    <img alt="Get it on IzzyOnDroid" src="https://gitlab.com/IzzyOnDroid/repo/-/raw/master/assets/IzzyOnDroidButtonGreyBorder_nofont.png" height="60">
</a>

<a href="https://codeberg.org/Freeyourgadget/Gadgetbridge/releases/">
    <img alt="Get it on Codeberg" src="https://get-it-on.codeberg.org/get-it-on-white-on-black.png" height="60">
</a>
<br><br>

[<img src="https://shields.rbtlog.dev/simple/nodomain.freeyourgadget.gadgetbridge" alt="RB Status">](https://shields.rbtlog.dev/nodomain.freeyourgadget.gadgetbridge)

- [Nightly releases](https://freeyourgadget.codeberg.page/fdroid/repo?fingerprint=CD381ECCC465AB324E21BCC335895615E07E70EE11E9FD1DF3C020C5194F00B2)
    - Nightly releases are updated more frequently and may be less stable than standard releases, and they are distributed by our F-Droid repository unlike standard releases.
- [List of changes](https://codeberg.org/Freeyourgadget/Gadgetbridge/src/master/CHANGELOG.md)

## Supported Devices

Please see the [Gadgets](https://gadgetbridge.org/gadgets/) page on the website for a complete list of supported devices.

## Features

Please see the [Features](https://gadgetbridge.org/basics/features/) page on the website.

## Authors

### Core Team (in order of first code contribution)

* Andreas Shimokawa
* Daniele Gobbetti
* José Rebelo
* Arjan Schrijver

### Former Core Contributors (currently inactive)

* Carsten Pfeiffer
* Petr Vaněk

### Additional contributors
* João Paulo Barraca (HPlus)
* Vitaly Svyastyn (NO.1 F1)
* Sami Alaoui (Teclast H30)
* "ladbsoft" (XWatch)
* Sebastian Kranz (ZeTime)
* Vadim Kaushan (ID115)
* "maxirnilian" (Lenovo Watch 9)
* "ksiwczynski", "mkusnierz", "mamutcho" (Lenovo Watch X Plus)
* Andreas Böhler (Casio)
* Jean-François Greffier (Mi Scale 2)
* Johannes Schmitt (BFH-16)
* Lukas Schwichtenberg (Makibes HR3)
* Daniel Dakhno (Fossil Q Hybrid, Fossil Hybrid HR)
* Gordon Williams (Bangle.js)
* Pavel Elagin (JYou Y5)
* Taavi Eomäe (iTag)
* Erik Bloß (TLW64)
* Yukai Li (Lefun)

## Contribute

See CONTRIBUTING.md for the contribution policy of Gadgetbridge.

Contributions are welcome, be it feedback, bug reports, documentation, translation, research or code. Feel free to work
on any of the open [issues](https://codeberg.org/Freeyourgadget/Gadgetbridge/issues);
just leave a comment that you're working on one to avoid duplicated work.

[Developer documentation](https://gadgetbridge.org/internals/development/project-overview/) - [Support for a new Device](https://gadgetbridge.org/internals/topics/support/) - [New Device Tutorial](https://gadgetbridge.org/internals/development/new-gadget/)

Translations can be contributed via https://hosted.weblate.org/projects/freeyourgadget/gadgetbridge/

## Community

If you would like to get in touch with other Gadgetbridge users and developers outside of Codeberg, you can do so via:
* Matrix: [`#gadgetbridge:matrix.org`](https://matrix.to/#/#gadgetbridge:matrix.org)

## Do you have further questions or feedback?

Feel free to open an issue on our issue tracker, but please:
- do not use the issue tracker as a forum, do not ask for ETAs and read the issue conversation before posting
- use the search functionality to ensure that your question wasn't already answered. Don't forget to check the **closed** issues as well!
- remember that this is a community project, people are contributing in their free time because they like doing so: don't take the fun away! Be kind and constructive.
- Do not ask for help regarding your own projects, unless they are Gadgetbridge related

## Having problems?

1. Open Gadgetbridge's settings and check the option to write log files
2. Reproduce the problem you encountered
3. Check the logfile at /sdcard/Android/data/nodomain.freeyourgadget.gadgetbridge/files/gadgetbridge.log
4. File an issue at https://codeberg.org/Freeyourgadget/Gadgetbridge/issues/new/choose and possibly provide the logfile

Alternatively you may use the standard logcat functionality to access the log.

## Code Licenses

* Gadgetbridge is licensed under the [AGPLv3](LICENSE)
* Files in app/src/main/java/net/osmand/ and app/src/main/aidl/net/osmand/ are taken from the [OsmAnd](https://osmand.net/) project, licensed under the GPLv3 by OsmAnd BV
* Files in app/src/main/java/net/e175/klaus/solarpositioning are taken from the [klausbrunner/solarpositioning](https://github.com/klausbrunner/solarpositioning) project, licensed under the MIT license by Klaus A. Brunner
* Files in app/src/main/java/org/bouncycastle are taken from the [Bouncy Castle](https://www.bouncycastle.org/java.html) project, licensed under the MIT license by The Legion of the Bouncy Castle Inc.
* Files in app/src/main/java/com/android/nQuant are taken from the [nQuant.android](https://github.com/mcychan/nQuant.android/) project, licensed under the Apache license by Miller Cy Chan
* Files in app/src/main/java/lineageos/ are taken from the [LineageOS](https://lineageos.org/) platform (formerly CyanogenMod), licensed under the Apache license by The CyanogenMod Project and LineageOS contributors
* Files in app/src/main/java/org/concentus are taken from the [Concentus](https://github.com/lostromb/concentus) project, licensed under the BSD-3 license by various holding parties
* Files in GBDaoGenerator/src/de/greenrobot are taken from the [greenDAO](https://codeberg.org/Freeyourgadget/greenDAO) project (Gadgetbridge's fork), licensed under the GPLv3 by Markus Junginger, greenrobot
* File app/src/main/java/nodomain/freeyourgadget/gadgetbridge/util/SearchPreferenceHighlighter.java is taken from [SearchPreference](https://github.com/ByteHamster/SearchPreference), licensed under the MIT license by ByteHamster
