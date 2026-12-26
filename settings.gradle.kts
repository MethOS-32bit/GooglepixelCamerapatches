rootProject.name = "googlepixelcamera-patches"

pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
    }
}

plugins {
    id("software.morphe.patches") version "2.3.0"
}

// Android API stubs for the Google Photos patches ported from MGP Patch.
include(":patches:stub")
