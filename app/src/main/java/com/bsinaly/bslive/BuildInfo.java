package com.bsinaly.bslive;
final class BuildInfo { static String version() { try { return App.I.getPackageManager().getPackageInfo(App.I.getPackageName(), 0).versionName; } catch (Exception e) { return "?"; } } }
