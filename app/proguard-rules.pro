# ProGuard / R8 rules for LiquidEars

# Keep Bluetooth reflection targets and companion components safe
-keep class com.liquidears.app.core.bluetooth.BluetoothConnectionReceiver { *; }
-keep class com.liquidears.app.core.bluetooth.EarbudCompanionService { *; }
-keep class com.liquidears.app.core.bluetooth.EarbudsWidgetProvider { *; }
-keep class com.liquidears.app.core.bluetooth.NoiseControlTileService { *; }

# Keep enum entries used by protocol tables & Compose state saving
-keepclassmembers enum com.liquidears.app.core.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers enum com.liquidears.app.core.audio.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
