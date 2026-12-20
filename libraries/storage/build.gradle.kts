plugins {
    id("drop2048.kotlin.multiplatform")
    alias(libs.plugins.androidxRoom)
}

android {
    namespace = "com.dangerfield.drop2048.libraries.storage"
}

room {
    schemaDirectory("$projectDir/schemas")
}

kotlin {
    sourceSets {
        androidMain.dependencies {
            api(libs.androidx.datastoreAndroid.core)
            api(libs.androidx.datastoreAndroid.core.okio)
            api(libs.androidx.datastoreAndroid.preferences)
        }

        commonMain.dependencies {
            api(libs.androidx.room.runtime)
            api(libs.androidx.sqlite.bundled)
            api(libs.androidx.datastore.core)
            api(libs.androidx.datastore.core.okio)
            api(libs.androidx.datastore.preferences)

            implementation(projects.libraries.core)
            implementation(projects.libraries.flowroutines)
            implementation(libs.kotlinx.serialization.json)
        }
    }
}