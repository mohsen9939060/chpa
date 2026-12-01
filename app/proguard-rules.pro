# Project-specific R8/ProGuard rules.

# SQLCipher for Android loads its classes from native code; keep them (rule from its README).
-keep,includedescriptorclasses class net.zetetic.database.** { *; }
-keep,includedescriptorclasses interface net.zetetic.database.** { *; }
