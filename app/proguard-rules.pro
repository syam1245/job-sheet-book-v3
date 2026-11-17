# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Release safety attributes for Gson, reflection, and annotations
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod
