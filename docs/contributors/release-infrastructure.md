# Release infrastructure

The release job stages signed Java libraries and JVM distributions after the checks pass for a verified tag.
The [build and release guide](../releasing.md) explains how to inspect, validate or publish the artifacts.

The public Java libraries use Maven Central coordinates. The runnable JVM CLI and viewer distributions belong
with the corresponding GitHub release. Record the checks performed for each operating system and JVM.
The viewer ZIP includes JavaFX for one OS and processor. Ship a native CLI download after the packaged
executable passes its checks on the target platform. [Desktop distributions](../../viewer/README.md#open-a-recording)

- [Compile and run the verification suites](runtime-qualification.md)
- [Verify the public Java libraries](../users/java-dependencies.md#verify-the-published-libraries)
