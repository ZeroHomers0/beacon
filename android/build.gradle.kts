plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.roborazzi) apply false
}

extra["beaconVersionCode"] = 18

extra["beaconVersionName"] = "1.4.0"
