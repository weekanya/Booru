package com.booru.app.core.model

data class TagSuggestion(
    val value: String,
    val label: String,
    val count: Int = 0,
    val type: String = ""
)

enum class SortOrder(val label: String) {
    NEWEST("Newest"),
    SCORE("Score"),
    RANDOM("Random")
}

data class BooruCredentials(
    val rule34UserId: String = "",
    val rule34ApiKey: String = "",
    val gelbooruUserId: String = "",
    val gelbooruApiKey: String = "",
    val customCredentials: Map<String, Pair<String, String>> = emptyMap()
)

open class BooruException(message: String, cause: Throwable? = null) : Exception(message, cause)

class BooruAuthException(
    val sourceKey: String,
    val statusCode: Int? = null,
    message: String = "Authentication required for $sourceKey"
) : BooruException(message)

class BooruHttpException(
    val sourceKey: String,
    val statusCode: Int,
    val retryAfterSec: Int? = null,
    message: String = "HTTP $statusCode from $sourceKey"
) : BooruException(message)

class BooruTimeoutException(
    val sourceKey: String,
    message: String = "Request to $sourceKey timed out"
) : BooruException(message)

class BooruNetworkException(cause: Throwable) : BooruException(cause.message ?: "Network unavailable", cause)

class BooruBlockedException(
    val sourceKey: String,
    message: String = "$sourceKey blocked the request"
) : BooruException(message)


enum class ContentType { PHOTOS, VIDEOS, GIFS }

data class SearchPage(
    val items: List<RemoteMedia>,
    val rawCount: Int,
    val failedSources: List<String> = emptyList()
)

