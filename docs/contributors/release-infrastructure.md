# Release infrastructure

The release job stages signed Java libraries and OS- and architecture-specific distributions after the
checks pass for a verified tag.
The [build and release guide](../releasing.md) explains how to inspect, validate or publish the artifacts.

The public Java libraries use Maven Central coordinates. GitHub Releases serves the runnable CLI and viewer.
Each target runner builds and tests its native CLI and bundles the viewer with JavaFX and a Java runtime.
Linux jobs also extract each installable package and launch the executable from the extraction.
[Download formats](../users/distributions.md)

- [Compile and run the verification suites](runtime-qualification.md)
- [Verify the public Java libraries](../users/java-dependencies.md#verify-the-published-libraries)
