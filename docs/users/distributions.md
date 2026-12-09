<!--
SPDX-FileCopyrightText: 2026 The DiagLog Authors
SPDX-License-Identifier: Apache-2.0
-->

# Install the DiagLog tools

Open the release on [GitHub](https://github.com/2pi-expressions/diaglog/releases) and expand **Assets**.
`diaglog` is the CLI. `diaglog-viewer` is the desktop app. Each platform-specific filename includes
its OS and CPU. On Linux or macOS, run `uname -m` to check your CPU. `aarch64` and `arm64`
refer to the same architecture. On Windows, see **Settings → System → About → System type**.

| Platform | Architectures | Downloads |
| --- | --- | --- |
| Linux | x86-64, ARM64 | `.deb` for Debian or Ubuntu, `.rpm` for RPM-based distributions, `.pkg.tar.zst` for Arch-compatible distributions, or `.tar.gz` |
| macOS | Intel, Apple Silicon | CLI ZIP or viewer `.app` in a ZIP |
| Windows | x86-64 | Unpack-and-run ZIPs |
| JVM CLI | Any platform with Java 17 or later | `jvm-any.zip` |

Native and portable Linux downloads target glibc 2.35 or newer. The viewer needs GTK 3 and a graphical
session. Linux packages put `diaglog` or `diaglog-viewer` on your path. Install a downloaded package with
`sudo apt install ./FILE.deb`, `sudo dnf install ./FILE.rpm`, or `sudo pacman -U ./FILE.pkg.tar.zst`.
The archive variants can be unpacked anywhere you can write.

On Windows, extract the complete ZIP and open the executable in the extracted folder. The viewer includes
its Java runtime. The native CLI supplies the Visual C++ runtime DLLs it uses in the same folder as
the executable. [Application-local Windows runtime files](https://learn.microsoft.com/en-us/cpp/windows/redistributing-visual-cpp-files)

On macOS, unpack the CLI and run `./diaglog --help`, or open the extracted viewer app. The release assets
include `diaglog.rb` and `diaglog-viewer.rb` for a Homebrew tap. Each cask selects the Intel or Apple Silicon
ZIP and verifies its SHA-256. The viewer app image uses ad hoc signing. macOS distribution signing and
notarization require separate Apple credentials. [Homebrew taps](https://docs.brew.sh/How-to-Create-and-Maintain-a-Tap)

Download `SHA256SUMS` from the same release to verify the archive or package before opening it.
On Linux, use `sha256sum --ignore-missing --check SHA256SUMS`. On macOS, compare the output of
`shasum -a 256 FILE` with its entry. On Windows, use `Get-FileHash FILE -Algorithm SHA256`.

GitHub also displays **Source code** archives for the tag. These contain the source checkout.
