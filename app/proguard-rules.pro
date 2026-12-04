# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in the Android SDK tools/proguard/proguard-android-optimize.txt file.
#
# Note: isMinifyEnabled is intentionally kept false in buildTypes.release
# because the sideload flavor bundles com.android.tools.build:apksig (which
# ships without consumer ProGuard rules and uses runtime reflection on
# @Asn1Class / @Asn1Field models in com.android.apksig.internal.asn1.* /
# pkcs7 / x509) alongside Navigation 3 @Serializable route keys. Enabling R8
# minification requires full on-device verification of APK generation &
# signing. If minification is enabled later, validate thoroughly on-device
# with rules such as:
#
# -keepattributes *Annotation*
# -keep @com.android.apksig.internal.asn1.Asn1Class class * { *; }
# -keepclassmembers class * {
#     @com.android.apksig.internal.asn1.Asn1Field *;
# }
# -keepclassmembers class * {
#     @kotlinx.serialization.Serializable <methods>;
# }
