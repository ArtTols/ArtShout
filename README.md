# ArtShout
A small FOSS SHOUTcast v1 microphone encoder for Android (MP3 via LAME, or AAC-LC; 44.1 kHz mono). LAME 3.100 (LGPL) is downloaded and compiled during the build.

## Build
Push this folder to a GitHub repo, open **Actions → Build APK**, and download the `ArtShout-debug` artifact.
Locally: JDK 17, Android SDK and Gradle 9.6.0, then `gradle assembleDebug`.

## Use
Enter the server's listening port (e.g. 8000); the app connects to port + 1.
The password and audio are sent unencrypted, as the protocol requires.

## License
Copyright (C) 2026 ArtApps

ArtShout is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

It is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See [LICENSE](LICENSE) for details.
