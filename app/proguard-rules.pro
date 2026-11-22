# Keep Room-generated code and Compose runtime intact.
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep class com.louay.storepos.data.local.** { *; }
-dontwarn androidx.room.**
-dontwarn org.json.**
