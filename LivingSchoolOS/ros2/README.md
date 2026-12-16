# LivingSchoolOS ROS 2 parallel workspace

This workspace is an isolated adapter layer. It does not replace the production
Node gateway, Pocket worker, Whisper service, Android protocol, or hardware
services. Build it after installing a supported ROS 2 distribution in a separate
environment.

The current Ubuntu host reports Ubuntu 26.04.1. Official Jazzy/Humble binaries
are not selected for that host; do not install them into the production OS.
The packages are prepared for ROS 2 Jazzy/Humble and are intended to run in a
supported container or after an authorized OS migration.
