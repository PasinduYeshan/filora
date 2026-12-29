# DTS and TrueHD decoder

What the Android apps play DTS, DTS-HD and TrueHD sound with when the device can neither
decode it nor pass it on to a receiver.

| Path | From | Licence |
| --- | --- | --- |
| `src/main/java`, `src/main/cpp`, `consumer-rules.pro` | [Media3 1.9.4](https://github.com/androidx/media/tree/1.9.4/libraries/decoder_ffmpeg)'s `decoder_ffmpeg`, unchanged, without its video renderer | Apache 2.0 |
| `src/main/jniLibs` | [FFmpeg 6.1.7](https://ffmpeg.org/releases/ffmpeg-6.1.7.tar.xz), unchanged, with that wrapper; built by `scripts/build-ffmpeg.sh` | LGPL 2.1 or later ([text](COPYING.LGPLv2.1)) |

Media3 doesn't publish this module, and the copies others publish are under the GPL.

- The libraries are in the repository, so building the apps needs no NDK. To change FFmpeg or
  its decoders, edit and run `scripts/build-ffmpeg.sh`, then commit the libraries.
- They are for ARM (32 and 64-bit), which TVs and phones use. On x86 the apps run without them.
- When Media3 is updated in `gradle/libs.versions.toml`, copy these files from the same version
  and rebuild.
