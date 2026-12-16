# Glass controls update

Updated the robot-stage controls using Apple Liquid Glass references:
- https://www.apple.com/newsroom/2025/06/apple-introduces-a-delightful-and-elegant-new-software-design/
- https://developer.apple.com/documentation/technologyoverviews/liquid-glass

One centered conversation toggle replaces separate Start and End buttons. Microphone and three-line menu controls use circular glass surfaces. The top-left clock uses a wider 112x64 dp capsule; the top-right battery percentage uses a 64x64 dp circle. Time is formatted as h:mm using the tablet's timezone, and both indicators update while the robot stage is visible. Menu now opens Settings on a single tap.

GlassDrawable provides translucent layered gradients, soft edge reflections, an inner rim and pressed highlights. This is an Android adaptation of the appearance; it does not use Apple's proprietary material or perform physical backdrop refraction. The stage background is black. The eyes and their renderer were not modified in this update.

All application Java sources compile and the debug APK builds. Physical appearance and touch acceptance require installation on the tablet. ADB access from this execution session remains blocked; use the working user terminal. No backend deployment is required for this visual update. No release was published.
