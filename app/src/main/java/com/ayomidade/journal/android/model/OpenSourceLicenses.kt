package com.ayomidade.journal.android.model

data class LicenseEntry(
    val name: String,
    val coordinate: String,
    val version: String,
    val licenseName: String,
    val copyright: String,
    val notice: String? = null,
)

/**
 * Authoritative registry of every runtime open source library and bundled font shipped in Velora.
 * Verified by OpenSourceLicensesTest against app/build.gradle.kts and gradle/libs.versions.toml.
 */
object OpenSourceLicenses {
    private const val APACHE_2 = "Apache License 2.0"
    private const val SIL_OFL = "SIL Open Font License 1.1"
    private const val AOSP_COPYRIGHT = "Copyright The Android Open Source Project"
    private const val JETBRAINS_COPYRIGHT = "Copyright JetBrains s.r.o. and Kotlin Programming Language contributors"

    private const val SQLCIPHER_NOTICE = """SQLCipher BSD 3-Clause License:
Copyright (c) 2008-2024, Zetetic LLC
All rights reserved.

Redistribution and use in source and binary forms, with or without modification, are permitted provided that the following conditions are met:
1. Redistributions of source code must retain the above copyright notice, this list of conditions and the following disclaimer.
2. Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the following disclaimer in the documentation and/or other materials provided with the distribution.
3. Neither the name of the Zetetic LLC nor the names of its contributors may be used to endorse or promote products derived from this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY ZETETIC LLC "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL ZETETIC LLC BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.

OpenSSL Notice (bundled cryptographic provider in sqlcipher-android):
This product includes software developed by the OpenSSL Project for use in the OpenSSL Toolkit (https://www.openssl.org/). OpenSSL 3.x is licensed under the Apache License 2.0. SQLite itself is in the public domain."""

    val entries: List<LicenseEntry> = listOf(
        LicenseEntry(
            name = "SQLCipher for Android",
            coordinate = "net.zetetic:sqlcipher-android",
            version = "4.6.1",
            licenseName = "BSD 3-Clause (with OpenSSL Apache 2.0)",
            copyright = "Copyright (c) 2008-2024 Zetetic LLC",
            notice = SQLCIPHER_NOTICE,
        ),
        LicenseEntry(
            name = "Jetpack Compose BOM",
            coordinate = "androidx.compose:compose-bom",
            version = "2024.09.00",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX Activity Compose",
            coordinate = "androidx.activity:activity-compose",
            version = "1.10.1",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX AppCompat",
            coordinate = "androidx.appcompat:appcompat",
            version = "1.7.1",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX Biometric",
            coordinate = "androidx.biometric:biometric",
            version = "1.1.0",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "Compose Material Icons Core",
            coordinate = "androidx.compose.material:material-icons-core",
            version = "BOM 2024.09.00",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "Compose Material Icons Extended",
            coordinate = "androidx.compose.material:material-icons-extended",
            version = "BOM 2024.09.00",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "Compose Material 3",
            coordinate = "androidx.compose.material3:material3",
            version = "BOM 2024.09.00",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "Compose Material 3 Window Size Class",
            coordinate = "androidx.compose.material3:material3-window-size-class",
            version = "BOM 2024.09.00",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "Compose UI",
            coordinate = "androidx.compose.ui:ui",
            version = "BOM 2024.09.00",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "Compose UI Graphics",
            coordinate = "androidx.compose.ui:ui-graphics",
            version = "BOM 2024.09.00",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "Compose UI Tooling Preview",
            coordinate = "androidx.compose.ui:ui-tooling-preview",
            version = "BOM 2024.09.00",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX Core KTX",
            coordinate = "androidx.core:core-ktx",
            version = "1.18.0",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX Core SplashScreen",
            coordinate = "androidx.core:core-splashscreen",
            version = "1.0.1",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX DataStore Preferences",
            coordinate = "androidx.datastore:datastore-preferences",
            version = "1.1.7",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX ExifInterface",
            coordinate = "androidx.exifinterface:exifinterface",
            version = "1.4.0",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX Fragment KTX",
            coordinate = "androidx.fragment:fragment-ktx",
            version = "1.8.6",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX Lifecycle Runtime Compose",
            coordinate = "androidx.lifecycle:lifecycle-runtime-compose",
            version = "2.8.7",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX Lifecycle Runtime KTX",
            coordinate = "androidx.lifecycle:lifecycle-runtime-ktx",
            version = "2.8.7",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX Lifecycle ViewModel Compose",
            coordinate = "androidx.lifecycle:lifecycle-viewmodel-compose",
            version = "2.8.7",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX Navigation Compose",
            coordinate = "androidx.navigation:navigation-compose",
            version = "2.8.9",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX Room KTX",
            coordinate = "androidx.room:room-ktx",
            version = "2.7.0",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX Room Runtime",
            coordinate = "androidx.room:room-runtime",
            version = "2.7.0",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX SQLite KTX",
            coordinate = "androidx.sqlite:sqlite-ktx",
            version = "2.5.0",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "AndroidX WorkManager Runtime KTX",
            coordinate = "androidx.work:work-runtime-ktx",
            version = "2.10.1",
            licenseName = APACHE_2,
            copyright = AOSP_COPYRIGHT,
        ),
        LicenseEntry(
            name = "Kotlinx Coroutines Android",
            coordinate = "org.jetbrains.kotlinx:kotlinx-coroutines-android",
            version = "1.10.2",
            licenseName = APACHE_2,
            copyright = JETBRAINS_COPYRIGHT,
        ),
        LicenseEntry(
            name = "Kotlinx Coroutines Core",
            coordinate = "org.jetbrains.kotlinx:kotlinx-coroutines-core",
            version = "1.10.2",
            licenseName = APACHE_2,
            copyright = JETBRAINS_COPYRIGHT,
        ),
        LicenseEntry(
            name = "Kotlinx Serialization JSON",
            coordinate = "org.jetbrains.kotlinx:kotlinx-serialization-json",
            version = "1.8.0",
            licenseName = APACHE_2,
            copyright = JETBRAINS_COPYRIGHT,
        ),
        LicenseEntry(
            name = "Kotlin Standard Library",
            coordinate = "org.jetbrains.kotlin:kotlin-stdlib",
            version = "2.4.21",
            licenseName = APACHE_2,
            copyright = JETBRAINS_COPYRIGHT,
        ),
        LicenseEntry(
            name = "Inter Font",
            coordinate = "font:inter",
            version = "Bundled",
            licenseName = SIL_OFL,
            copyright = "Copyright 2020 The Inter Project Authors",
        ),
        LicenseEntry(
            name = "Lora Font",
            coordinate = "font:lora",
            version = "Bundled",
            licenseName = SIL_OFL,
            copyright = "Copyright 2019 The Lora Project Authors (Cyreal)",
        ),
        LicenseEntry(
            name = "Space Grotesk Font",
            coordinate = "font:space_grotesk",
            version = "Bundled",
            licenseName = SIL_OFL,
            copyright = "Copyright 2018 The Space Grotesk Project Authors (Florian Karsten)",
        ),
    )
}
