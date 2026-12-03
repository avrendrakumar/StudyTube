package com.example.data.api

import com.example.data.model.GoogleUserInfoResponse
import com.example.data.model.OAuthTokenResponse
import com.example.data.model.YouTubeChannelListResponse
import com.example.data.model.YouTubePlaylistItemsResponse
import com.example.data.model.YouTubePlaylistListResponse
import com.example.data.model.YouTubeRatingResponse
import com.example.data.model.YouTubeSearchResponse
import com.example.data.model.YouTubeSubscriptionListResponse
import com.example.data.model.YouTubeVideoListResponse
import retrofit2.Response
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

interface YouTubeApiService {

    /**
     * Strictly Education-Only YouTube Data API v3 search endpoint.
     * Enforces part=snippet, type=video, videoCategoryId=27 (Education),
     * safeSearch=strict, videoEmbeddable=true, videoDuration=(medium|long), maxResults=20.
     */
    @GET("search")
    suspend fun searchEducationVideos(
        @Query("q") query: String? = null,
        @Query("channelId") channelId: String? = null,
        @Query("order") order: String = "relevance",
        @Query("part") part: String = "snippet",
        @Query("type") type: String = "video",
        @Query("videoCategoryId") videoCategoryId: String = "27",
        @Query("safeSearch") safeSearch: String = "strict",
        @Query("videoEmbeddable") videoEmbeddable: String = "true",
        @Query("videoDuration") videoDuration: String = "medium",
        @Query("maxResults") maxResults: Int = 20,
        @Query("key") apiKey: String? = null,
        @Header("Authorization") authorization: String? = null,
    ): Response<YouTubeSearchResponse>

    @GET("videos")
    suspend fun getVideosById(
        @Query("id") ids: String,
        @Query("part") part: String = "snippet,contentDetails,statistics,status",
        @Query("key") apiKey: String? = null,
        @Header("Authorization") authorization: String? = null,
    ): Response<YouTubeVideoListResponse>

    @GET("videos")
    suspend fun getMyLikedVideos(
        @Header("Authorization") authorization: String,
        @Query("myRating") myRating: String = "like",
        @Query("part") part: String = "snippet,contentDetails,statistics,status",
        @Query("maxResults") maxResults: Int = 30,
        @Query("key") apiKey: String? = null,
    ): Response<YouTubeVideoListResponse>

    @GET("channels")
    suspend fun getChannelsById(
        @Query("id") ids: String,
        @Query("part") part: String = "snippet,contentDetails",
        @Query("key") apiKey: String? = null,
        @Header("Authorization") authorization: String? = null,
    ): Response<YouTubeChannelListResponse>

    @GET("channels")
    suspend fun getMyChannel(
        @Header("Authorization") authorization: String,
        @Query("mine") mine: Boolean = true,
        @Query("part") part: String = "snippet,statistics",
        @Query("key") apiKey: String? = null,
    ): Response<YouTubeChannelListResponse>

    @GET("subscriptions")
    suspend fun getMySubscriptions(
        @Header("Authorization") authorization: String,
        @Query("mine") mine: Boolean = true,
        @Query("part") part: String = "snippet",
        @Query("order") order: String = "relevance",
        @Query("maxResults") maxResults: Int = 30,
        @Query("key") apiKey: String? = null,
    ): Response<YouTubeSubscriptionListResponse>

    @GET("playlists")
    suspend fun getMyPlaylists(
        @Header("Authorization") authorization: String,
        @Query("mine") mine: Boolean = true,
        @Query("part") part: String = "snippet,contentDetails",
        @Query("maxResults") maxResults: Int = 25,
        @Query("key") apiKey: String? = null,
    ): Response<YouTubePlaylistListResponse>

    @GET("playlistItems")
    suspend fun getPlaylistItems(
        @Query("playlistId") playlistId: String,
        @Query("part") part: String = "snippet",
        @Query("maxResults") maxResults: Int = 25,
        @Query("key") apiKey: String? = null,
        @Header("Authorization") authorization: String? = null,
    ): Response<YouTubePlaylistItemsResponse>

    @GET("videos/getRating")
    suspend fun getVideoRating(
        @Header("Authorization") authorization: String,
        @Query("id") videoId: String,
        @Query("key") apiKey: String? = null,
    ): Response<YouTubeRatingResponse>

    @POST("videos/rate")
    suspend fun rateVideo(
        @Header("Authorization") authorization: String,
        @Query("id") videoId: String,
        @Query("rating") rating: String,
        @Query("key") apiKey: String? = null,
    ): Response<Unit>
}

interface GoogleAuthApiService {

    @GET("https://www.googleapis.com/oauth2/v2/userinfo")
    suspend fun getUserInfo(
        @Header("Authorization") authorization: String,
    ): Response<GoogleUserInfoResponse>

    @FormUrlEncoded
    @POST("https://oauth2.googleapis.com/token")
    suspend fun exchangeAuthorizationCode(
        @Field("code") code: String,
        @Field("client_id") clientId: String,
        @Field("redirect_uri") redirectUri: String,
        @Field("code_verifier") codeVerifier: String,
        @Field("grant_type") grantType: String = "authorization_code",
    ): Response<OAuthTokenResponse>

    @FormUrlEncoded
    @POST("https://oauth2.googleapis.com/token")
    suspend fun refreshAccessToken(
        @Field("refresh_token") refreshToken: String,
        @Field("client_id") clientId: String,
        @Field("grant_type") grantType: String = "refresh_token",
    ): Response<OAuthTokenResponse>
}
