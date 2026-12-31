package moe.shizuku.manager.management

enum class AppFilter {
    ALL,
    AUTHORIZED,
    UNAUTHORIZED
}

class AppListHeader(
    val filter: AppFilter,
    val onFilterChanged: (AppFilter) -> Unit
)
