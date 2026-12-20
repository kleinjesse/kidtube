package com.kidtube.app

data class Channel(val id: String, val title: String)

data class Video(
    val id: String,
    val title: String,
    val channelId: String,
    val channelTitle: String,
    val published: String,
) {
    val thumb get() = "https://i.ytimg.com/vi/$id/mqdefault.jpg"
}

sealed interface Screen {
    data object Home : Screen
    data class ChannelPage(val id: String) : Screen
    data class Player(val videos: List<Video>, val index: Int, val back: Screen) : Screen
    data object Parent : Screen
}

data class ImportPreview(val channels: List<Channel>, val problems: List<String>)
