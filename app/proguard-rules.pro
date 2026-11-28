# TimeLens ProGuard Rules
# Hilt, Room y Glance ya empaquetan sus propias consumer-proguard-rules;
# aquí conservamos solo las reglas mínimas específicas del proyecto.

-keepclassmembers class * extends androidx.room.RoomDatabase {
    void clearAllTables();
}
