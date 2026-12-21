pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "vega-vpn"

include(
    ":app",
    // Core modules
    ":core:model",
    ":core:designsystem",
    ":core:crypto",
    ":core:database",
    ":core:diagnostics",
    ":core:network",
    ":core:parser",
    ":core:smartconnect",
    ":core:vpn",
    // Engine modules
    ":engine:api",
    ":engine:tunbridge",
    ":engine:singbox",
    ":engine:xray",
    ":engine:openvpn",
    ":engine:amneziawg",
    ":engine:arman",
    ":engine:mtproto",
    // Feature modules
    ":feature:dashboard",
    ":feature:servers",
    ":feature:engines",
    ":feature:importer",
    ":feature:subscriptions",
    ":feature:vault",
    ":feature:smartconnect",
    ":feature:stats",
    ":feature:diagnostics",
    ":feature:settings",
    // Benchmark / Baseline Profile
    ":benchmark",
)
