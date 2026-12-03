package com.example.ui.navigation

sealed class Screen(val route: String, val title: String) {
    object Home : Screen("home", "Home")
    object Movies : Screen("movies", "Movies")
    object Live : Screen("live", "LIVE")
    object Search : Screen("search", "Search")
    object Downloads : Screen("downloads", "Downloads")
    object Anime : Screen("anime", "Anime")
}
