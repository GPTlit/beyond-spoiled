package com.example.data.model

data class FmhyResource(
    val id: String,
    val category: String,
    val title: String,
    val description: String,
    val url: String,
    val tags: List<String> = emptyList(),
    val isBookmarked: Boolean = false
)
