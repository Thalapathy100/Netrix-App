# Netrix R8 Hardening & Obfuscation Rules
-repackageclasses 'nx'
-allowaccessmodification
-optimizationpasses 5
-keepattributes *Annotation*

-keep class com.nikhil.netrix.SecurityDeviceAdminReceiver { *; }
-keep class com.nikhil.netrix.PowerBlockAccessibilityService { *; }
-keep class com.nikhil.netrix.EmergencySmsReceiver { *; }
-keep class com.nikhil.netrix.SimChangeReceiver { *; }
-keep class com.nikhil.netrix.TrackerForegroundService { *; }

-dontwarn javax.mail.**
-dontwarn javax.activation.**
