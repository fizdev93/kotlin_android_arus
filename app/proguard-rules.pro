-keepattributes *Annotation*, InnerClasses, Signature, Exceptions
-dontnote kotlinx.serialization.**

-keep,includedescriptorclasses class id.arus.app.**$$serializer { *; }
-keepclassmembers class id.arus.app.** {
    *** Companion;
}
-keepclasseswithmembers class id.arus.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
