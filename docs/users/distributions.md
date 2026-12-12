<!--
SPDX-FileCopyrightText: 2026 The DiagLog Authors
SPDX-License-Identifier: Apache-2.0
-->

# Install the DiagLog CLI and viewer

For package-managed installation and updates, add the [2π Expressions package feed](https://github.com/2pi-expressions/packages)
for APT, DNF, pacman, Homebrew, or Scoop. The steps below use individual downloads.

Open a [GitHub release](https://github.com/2pi-expressions/diaglog/releases) and expand **Assets**. Choose
`diaglog-…` for the command line or `diaglog-viewer-…` for the desktop app. The native CLI and the viewer
run without a separate Java installation. The GitHub-generated **Source code** ZIP and tarball are for building from source.

| Platform | Match the filename to your computer |
| --- | --- |
| Linux | Run `uname -m`. Choose `linux-x86_64` for `x86_64` or `linux-arm64` for `aarch64`. |
| macOS | Open **Apple menu → About This Mac**. Choose `macos-arm64` for an Apple chip or `macos-x86_64` for Intel. |
| Windows | Open **Settings → System → About** and check **System type**. The portable ZIPs are `windows-x86_64`. |

Save [the release checksum file](#verify-the-download) with the package or archive if you want to check it before running it.
To follow the launch examples, save the [compact import log](../../examples/compact-import/log/message-first.log)
as `message-first.log` in your download directory. The viewer takes a recording path at startup.

## Linux

The Linux downloads use glibc 2.35 or newer. Run `getconf GNU_LIBC_VERSION` to check your system. The
viewer also needs GTK 3 and a graphical session. For an older glibc or a musl distribution such as Alpine,
use the [JVM CLI](#jvm-cli) on a Java runtime for your distribution.

For a system-wide install, download the package for your distribution. Open a terminal in the download
directory and substitute the actual filename for `FILE` in the command.

| Distribution | Package extension | Command |
| --- | --- | --- |
| Debian, Ubuntu, and derivatives | `.deb` | `sudo apt install ./FILE.deb` |
| Fedora and compatible RPM-based distributions | `.rpm` | `sudo dnf install ./FILE.rpm` |
| Arch Linux and compatible distributions | `.pkg.tar.zst` | `sudo pacman -U ./FILE.pkg.tar.zst` |

After installation, run `diaglog --version` to check the CLI or `diaglog-viewer message-first.log` to open the sample.
To run without administrator access, use the `.tar.gz` from the release. Extract it with
`tar -xzf FILE.tar.gz` and run the launcher from the directory where you extracted it.

```sh
./diaglog/diaglog --version
./diaglog-viewer/bin/diaglog-viewer message-first.log
```

Keep the viewer directory together so the launcher can find its bundled runtime.

## macOS

Download the `native-macos-….zip` for the CLI or `portable-macos-….zip` for the viewer. Double-click
the ZIP in Finder or run `unzip FILE.zip`. In Terminal, from the directory containing the extracted
folder or app, run the command for your download.

```sh
./diaglog/diaglog --version
open -n -a "$PWD/diaglog-viewer.app" --args "$PWD/message-first.log"
```

The app uses ad hoc signing. If macOS blocks your download, verify its checksum and follow Apple's
instructions for opening a download you trust.
[Apple's guide to opening apps safely](https://support.apple.com/en-us/102445)

The release provides `diaglog.rb` and `diaglog-viewer.rb` for use in a Homebrew tap. The ZIPs above
are the direct download route. [Homebrew tap documentation](https://docs.brew.sh/How-to-Create-and-Maintain-a-Tap)

## Windows

Download the `native-windows-x86_64.zip` for the CLI or `portable-windows-x86_64.zip` for the viewer.
In File Explorer, right-click the ZIP and choose **Extract All**. Open PowerShell in the extraction
destination. For the viewer, put `message-first.log` in that directory alongside the extracted
`diaglog-viewer` folder. Run the command for your download.

```powershell
.\diaglog\diaglog.exe --version
.\diaglog-viewer\diaglog-viewer.exe (Resolve-Path .\message-first.log).Path
```

Keep the CLI executable with the supplied Visual C++ DLLs and the viewer with its `runtime` directory.

## JVM CLI

If you already have Java 17 or newer, extract the `jvm-any.zip` for the CLI and open a terminal in
its top-level `diaglog-…` folder. Run `./bin/diaglog --version` on Linux or macOS, or
`.\bin\diaglog.bat --version` in PowerShell. Keep `bin` and `lib` together.

## Verify the download

Put `SHA256SUMS` from the same release next to the downloaded file. On Linux, run
`sha256sum --ignore-missing --check SHA256SUMS`. On macOS, run `shasum -a 256 FILE`. In PowerShell,
run `Get-FileHash -Path .\FILE -Algorithm SHA256`. For the latter two commands, substitute the filename
and compare the result with the matching line in `SHA256SUMS`.

## Try a recording

Run the following in the directory with `message-first.log`, substituting the launcher path above if
the CLI is outside your `PATH`.

```sh
diaglog query --context file=north.csv --full-context --format markdown message-first.log
```

The result lists events whose diagnostic context matches `file=north.csv`. In the viewer,
open the same file to browse events and nested scopes. [Inspection tutorial](tutorial/inspection.md)
