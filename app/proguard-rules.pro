# Keep runtime reflection models used by com.android.tools.build:apksig in the sideload flavor
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep @com.android.apksig.internal.asn1.Asn1Class class * { *; }
-keepclassmembers class * {
    @com.android.apksig.internal.asn1.Asn1Field *;
}
-keep class com.android.apksig.internal.asn1.** { *; }
-keep class com.android.apksig.internal.pkcs7.** { *; }
-keep class com.android.apksig.internal.x509.** { *; }
