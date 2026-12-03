package ru.protolink.communicator.data.api

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

data class LoginRequest(val login: String, val password: String)
data class LoginResponse(
    @SerializedName("accessToken") val accessToken: String?,
    @SerializedName("token") val token: String?,
    @SerializedName("refreshToken") val refreshToken: String?,
    @SerializedName("expirationTime") val expirationTime: String?,
    @SerializedName("userId") val userId: String?,
    @SerializedName("id") val id: String?,
    @SerializedName("login") val login: String?,
    @SerializedName("error") val error: String? = null
)

data class RegisterRequest(val email: String, val password: String)
data class RegisterResponse(
    @SerializedName("success") val success: Boolean? = null,
    @SerializedName("userUpdated") val userUpdated: Boolean? = null,
    @SerializedName("emailError") val emailError: String? = null,
    @SerializedName("error") val error: String? = null
)

data class ChangePasswordRequest(
    val currentPassword: String,
    val newPassword: String
)

data class ChangePasswordResponse(
    @SerializedName("success") val success: Boolean? = null,
    @SerializedName("error") val error: String? = null
)

data class GetEntitiesRequest(
    val ids: List<String>? = null,
    val parentIds: List<String>? = null,
    /** Immediate parents of these ids (API IdsToFindParents). */
    val idsToFindParents: List<String>? = null,
    val skip: Int = 0,
    val take: Int? = 200,
    val includeValues: Boolean = true,
    val showHidden: Boolean = false,
    /**
     * When true with multiple parentIds, server ORs parents (Force batch inventory).
     * Default false keeps AND (Contacts bag). Requires deployed Api that understands the flag.
     */
    val parentIdsMatchAny: Boolean = false,
    /** 1 id = self-chat; 2 ids = pair. Server filters sender:/receiver:, newest-first. */
    val conversationUserIds: List<String>? = null,
    /** MGC1 group history — XOR with conversationUserIds (NFR-GRAPH-MGC1 / CHATS1). */
    val conversationGroupId: String? = null,
    /** S6 Shared with me: list caller's direct share roots (no parentIds). */
    val sharedWithMe: Boolean = false
)

/** POST api/entities/SearchEntities — title hits for heal name-search discover. */
data class SearchEntitiesRequest(
    @SerializedName("query") val query: String,
    @SerializedName("skip") val skip: Int = 0,
    @SerializedName("take") val take: Int? = 50,
    @SerializedName("parentId") val parentId: String? = null,
    @SerializedName("typeEntityIds") val typeEntityIds: List<String>? = null,
    @SerializedName("includeHidden") val includeHidden: Boolean = false,
    @SerializedName("lang") val lang: String? = null
)

data class SearchEntitiesResponse(
    @SerializedName("items") val items: List<SearchEntityItemDto>? = null,
    @SerializedName("skip") val skip: Int = 0,
    @SerializedName("take") val take: Int = 0,
    @SerializedName("hasMore") val hasMore: Boolean = false,
    @SerializedName("truncated") val truncated: Boolean = false
)

data class SearchEntityItemDto(
    @SerializedName("id") val id: String? = null,
    @SerializedName("code") val code: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("snippet") val snippet: String? = null,
    @SerializedName("typeTag") val typeTag: String? = null,
    @SerializedName("typeEntityId") val typeEntityId: String? = null,
    @SerializedName("updateTime") val updateTime: String? = null,
    @SerializedName("score") val score: Int = 0
)

data class EntityDto(
    val id: String,
    val code: String?,
    /** Cube type id — typeCloudFolder / typeCloudFile (Code is display name). */
    @SerializedName("typeEntityId") val typeEntityId: String? = null,
    val version: Int = 0,
    val creationTime: String? = null,
    val updateTime: String? = null,
    val values: List<EntityValueDto>? = null,
    val userWhoCreatedId: String? = null,
    /** Populated for Shared with me rows — effective CanWrite from the caller's direct grant(s). */
    val canWrite: Boolean? = null,
    /** Cloud folder parent axis — Force MatchAny batch attribution. */
    val mainParentId: String? = null
)

/** Minimal GetEntity payload (share paste + MainParent axis AT-PC5). */
data class GetEntityCardDto(
    val id: String?,
    val name: String? = null,
    val code: String? = null,
    val mainParentId: String? = null
)

data class EntityValueDto(
    val value: JsonElement?,
    val parents: List<String>? = null,
    /** API type name: StringValue / DateTimeValue / … — needed for full-rewrite UpdateEntity. */
    val type: String? = null
)

data class AddEntityRequest(
    val code: String,
    val parentIds: List<String>,
    val values: List<AddValueRequest>? = null,
    /** Peer read (CanWrite=false) so the other user can load the message via GetEntities. */
    val permissions: List<AddPermissionRequest>? = null
)

/**
 * Batch create row for [ProtoLinkApi.addEntities].
 * Optional [tempId] becomes Entity.Id and may appear in later items' parentIds.
 */
data class AddEntitiesItemRequest(
    val code: String,
    val parentIds: List<String>,
    val values: List<AddValueRequest>? = null,
    val permissions: List<AddPermissionRequest>? = null,
    val tempId: String? = null
)

data class AddEntitiesRequest(
    val items: List<AddEntitiesItemRequest>
)

data class AddEntitiesResponse(
    val ids: List<String>? = null
)

data class AddPermissionRequest(
    val permissionForId: String,
    val canWrite: Boolean = false,
    /** Used by standalone AddPermission; ignored when nested under AddEntity. */
    val id: String? = null,
    /** Folder Share Add people: D1-stamp children. Default false keeps messenger/file root grants. */
    val includeSubtree: Boolean = false
)

/** api/Entities/GetPermissions row (M3 shareability). */
data class EntityPermissionDto(
    val id: String? = null,
    val permissionForId: String? = null,
    val permissionForCode: String? = null,
    val canWrite: Boolean = false,
    val isUser: Boolean = false,
    val principalKind: String? = null,
    val displayName: String? = null,
    val inheritedFromEntityId: String? = null
)

data class AddValueRequest(
    /** Matches API TypeOfValue: String=0, Int=1, Double=2, DateTime=3, File=4 */
    val type: Int = TYPE_STRING,
    val value: Any,
    val parentIds: List<String> = emptyList()
) {
    companion object {
        const val TYPE_STRING = 0
        const val TYPE_DATETIME = 3
    }
}

/**
 * Body for POST api/Entities/UpdateEntity.
 * [values] must list every field for the new version — the API does not merge prior values.
 */
data class UpdateEntityRequest(
    val id: String,
    val code: String = "",
    val name: String = "",
    val description: String = "",
    val codeIsUnique: Boolean = false,
    val viewIds: List<String> = emptyList(),
    val mainParentId: String? = null,
    val order: Int = 0,
    val hidden: Boolean = false,
    val values: List<AddValueRequest> = emptyList()
)

data class DeleteEntityRequest(val id: String)
data class AddParentRequest(val id: String, val parentId: String)
data class RemoveParentRequest(val id: String, val parentId: String)
data class IdResponse(val id: String?)

data class SendCommandRequest(
    val commandType: String,
    val targetUserId: String,
    val parameters: Map<String, Any?>
)

data class UserDto(
    val id: String?,
    val login: String?,
    val name: String?
)

data class ApiVersionInfoDto(
    val version: String?,
    val buildDate: String?,
    val framework: String?
)

data class ServerVersionResponseDto(
    val api: ApiVersionInfoDto?
)

interface ProtoLinkApi {
    @POST("api/Authentication/login")
    suspend fun login(@Body body: LoginRequest): LoginResponse

    @POST("api/Authentication/register")
    suspend fun register(
        @Body body: RegisterRequest,
        @Query("lang") lang: String
    ): RegisterResponse

    @POST("api/Authentication/changePassword")
    suspend fun changePassword(@Body body: ChangePasswordRequest): Response<ChangePasswordResponse>

    @GET("api/Version")
    suspend fun getVersion(): ServerVersionResponseDto

    @GET("api/Authentication/GetUserById")
    suspend fun getUserById(@Query("userId") userId: String): UserDto

    /** Friends / Share Add paste: resolve registered email/login. */
    @GET("api/Authentication/GetUser")
    suspend fun getUser(@Query("login") login: String): UserDto

    @POST("api/Entities/GetEntities")
    suspend fun getEntities(@Body body: GetEntitiesRequest): List<EntityDto>

    /**
     * Title search (heal same-named discover when CloudRoot child paging misses Drive
     * canonical under files-first pollution — FORCE_HEAL_DISCOVER_MISS_DRIVE_898).
     * Path casing matches web SearchPalette (`api/entities/...`).
     */
    @POST("api/entities/SearchEntities")
    suspend fun searchEntities(
        @Body body: SearchEntitiesRequest,
        @Query("fromCache") fromCache: Boolean = false
    ): retrofit2.Response<SearchEntitiesResponse>

    /** GetEntity card — name + mainParentId (AT-PC5). */
    @GET("api/Entities/GetEntity/{id}")
    suspend fun getEntity(
        @Path("id") id: String,
        @Query("fromCache") fromCache: Boolean = true
    ): GetEntityCardDto

    @POST("api/Entities/AddEntity")
    suspend fun addEntity(@Body body: AddEntityRequest): IdResponse

    /** Batch parent+children create; response ids match request order. */
    @POST("api/Entities/AddEntities")
    suspend fun addEntities(@Body body: AddEntitiesRequest): AddEntitiesResponse

    @POST("api/Entities/AddValue/{entityId}")
    suspend fun addValue(@Path("entityId") entityId: String, @Body body: AddValueRequest): ResponseBody

    @POST("api/Entities/UpdateEntity")
    suspend fun updateEntity(@Body body: UpdateEntityRequest): ResponseBody

    @POST("api/Entities/DeleteEntity")
    suspend fun deleteEntity(@Body body: DeleteEntityRequest): ResponseBody

    @POST("api/Entities/AddParent")
    suspend fun addParent(@Body body: AddParentRequest): ResponseBody

    @POST("api/Entities/RemoveParent")
    suspend fun removeParent(@Body body: RemoveParentRequest): ResponseBody

    @POST("api/Entities/AddPermission")
    suspend fun addPermission(@Body body: AddPermissionRequest): ResponseBody

    @GET("api/Entities/GetPermissions")
    suspend fun getPermissions(@Query("entityId") entityId: String): List<EntityPermissionDto>

    @Streaming
    @GET("api/Files/getFile/{id}")
    suspend fun getFile(@Path("id") id: String): Response<ResponseBody>

    /** Resized preview (M6). Mime is not trusted — caller must verify image content-type/decode. */
    @Streaming
    @GET("api/Files/getImage/{id}")
    suspend fun getImage(
        @Path("id") id: String,
        @Query("width") width: Int,
        @Query("height") height: Int
    ): Response<ResponseBody>

    @Multipart
    @POST("api/Files/addFile")
    suspend fun addFile(
        @Part("EntityId") entityId: RequestBody,
        @Part file: MultipartBody.Part
    ): ResponseBody

    /** Prefer Api Chats-union (NFR-GRAPH-CHATS1 PeerRows ∪ GroupRows). */
    @GET("api/Messenger/chats")
    suspend fun getMessengerChats(): ResponseBody

    /** NDC1 Prefer Api CreateGroup — no FE invent ParentIds. */
    @POST("api/Messenger/groups")
    suspend fun createMessengerGroup(
        @Body body: CreateMessengerGroupRequest
    ): Response<CreateMessengerGroupResponse>

    /** NFR-API-MGC-LEAVE1 Prefer Api self-leave — no SoftHide-as-leave. */
    @POST("api/Messenger/groups/{groupId}/leave")
    suspend fun leaveMessengerGroup(
        @Path("groupId") groupId: String
    ): Response<LeaveMessengerGroupResponse>

    /** NFR-API-MGC-RR1 Prefer Api Soft receipts batch mark-read — no FE invent ParentIds. */
    @POST("api/Messenger/groups/{groupId}/messages/read")
    suspend fun markMessengerGroupMessagesRead(
        @Path("groupId") groupId: String,
        @Body body: MarkMessengerGroupMessagesReadRequest
    ): Response<ResponseBody>

    /** NFR-API-MGC-RR1 Prefer Api Soft receipts single-message mark-read. */
    @POST("api/Messenger/messages/{messageId}/read")
    suspend fun markMessengerMessageRead(
        @Path("messageId") messageId: String,
        @Body body: MarkMessengerMessageReadRequest
    ): Response<ResponseBody>

    /** Prefer Api group unread count (RR1 derivation; no dual ledger). */
    @GET("api/Messenger/groups/{groupId}/unread")
    suspend fun getMessengerGroupUnread(
        @Path("groupId") groupId: String
    ): Response<MessengerGroupUnreadResponse>

    /**
     * Cycle-2 atomic messenger media send (client-contract §9).
     * Exactly one of partnerUserId / conversationGroupId (MGC1 XOR).
     */
    @Multipart
    @POST("api/Messenger/sendWithAttachments")
    suspend fun sendWithAttachments(
        @Part("partnerUserId") partnerUserId: RequestBody?,
        @Part("conversationGroupId") conversationGroupId: RequestBody?,
        @Part("chatFolderId") chatFolderId: RequestBody?,
        @Part("bodyText") bodyText: RequestBody?,
        @Part("existingAttachmentIds") existingAttachmentIds: RequestBody,
        @Part files: List<MultipartBody.Part>
    ): SendWithAttachmentsResponse

    /** NFR-API-MSG-MED1 / M15 Prefer Api edit — sender-only body rewrite + edited: marker. */
    @PUT("api/Messenger/messages/{messageId}")
    suspend fun editMessengerMessage(
        @Path("messageId") messageId: String,
        @Body body: EditMessengerMessageRequest
    ): Response<EditMessengerMessageResponse>

    /** NFR-API-MSG-MED1 / M15 Prefer Api soft delete — status:deleted tombstone (M5 Cloud intact). */
    @POST("api/Messenger/messages/{messageId}/delete")
    suspend fun deleteMessengerMessage(
        @Path("messageId") messageId: String
    ): Response<DeleteMessengerMessageResponse>

    @POST("api/commands/send")
    suspend fun sendCommand(@Body body: SendCommandRequest): ResponseBody

    /** Share sheet (AT-S41) — guest links + grants. */
    @POST("api/Share/Create")
    suspend fun createShareLink(@Body body: CreateShareLinkRequest): CreateShareLinkResult

    @GET("api/Share/List")
    suspend fun listShareLinks(@Query("entityId") entityId: String): List<ShareLinkListItemDto>

    @POST("api/Share/Update")
    suspend fun updateShareLink(@Body body: UpdateShareLinkRequest): ResponseBody

    @POST("api/Share/Revoke")
    suspend fun revokeShareLink(@Body body: RevokeShareLinkRequest): ResponseBody

    @GET("api/Share/ListGrants")
    suspend fun listShareGrants(@Query("entityId") entityId: String): List<ShareGrantDto>

    /** UX §7b / AT-S46: remove caller's direct personal grant (Can view OK). Idempotent. */
    @POST("api/Share/LeaveSharedWithMe")
    suspend fun leaveSharedWithMe(@Body body: LeaveSharedWithMeRequest): LeaveSharedWithMeResult

    /** E12 owner me-only: detach My Cloud parent relations; keep grants/binaries. */
    @POST("api/Share/DetachFromMyCloud")
    suspend fun detachFromMyCloud(@Body body: DetachFromMyCloudRequest): DetachFromMyCloudResult

    /** E12 CanWrite for-all: revoke external grants + cascade DeleteEntity. */
    @POST("api/Share/DeleteSharedForAll")
    suspend fun deleteSharedForAll(@Body body: DeleteSharedForAllRequest): DeleteSharedForAllResult

    /** Shared by me outbound inventory (AT-S51 / AT-S54). Signed-in user JWT only. */
    @GET("api/Share/ListSharedByMe")
    suspend fun listSharedByMe(
        @Query("skip") skip: Int = 0,
        @Query("take") take: Int? = 100
    ): List<SharedByMeRootDto>

    @POST("api/Entities/RemovePermission")
    suspend fun removePermission(@Body body: RemovePermissionRequest): ResponseBody
}

data class SendWithAttachmentsResponse(
    @SerializedName("messageId") val messageId: String?,
    @SerializedName("attachmentIds") val attachmentIds: List<String>? = null
)

data class EditMessengerMessageRequest(
    val bodyText: String = ""
)

data class EditMessengerMessageResponse(
    @SerializedName("messageId") val messageId: String? = null,
    @SerializedName("editedAt") val editedAt: String? = null
)

data class DeleteMessengerMessageResponse(
    @SerializedName("messageId") val messageId: String? = null,
    @SerializedName("deleted") val deleted: Boolean? = null
)

data class CreateMessengerGroupRequest(
    val title: String,
    val memberUserIds: List<String>
)

data class CreateMessengerGroupResponse(
    @SerializedName("groupId") val groupId: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("memberUserIds") val memberUserIds: List<String>? = null,
    @SerializedName("messagesToGroupBagId") val messagesToGroupBagId: String? = null,
    @SerializedName("reused") val reused: Boolean? = null,
    @SerializedName("conversationGroupId") val conversationGroupId: String? = null
)

data class LeaveMessengerGroupResponse(
    @SerializedName("conversationGroupId") val conversationGroupId: String? = null,
    @SerializedName("detachedUserId") val detachedUserId: String? = null,
    @SerializedName("reason") val reason: String? = null,
    @SerializedName("leftAt") val leftAt: String? = null,
    @SerializedName("remainingMemberCount") val remainingMemberCount: Int? = null
)

data class MarkMessengerGroupMessagesReadRequest(
    val messageIds: List<String>
)

data class MarkMessengerMessageReadRequest(
    val conversationGroupId: String
)

data class MessengerGroupUnreadResponse(
    @SerializedName("conversationGroupId") val conversationGroupId: String? = null,
    @SerializedName("unreadCount") val unreadCount: Int? = null
)

data class CreateShareLinkRequest(
    val entityId: String,
    val label: String? = null,
    val expiresAt: String? = null,
    val neverExpires: Boolean = false,
    val includeSubtree: Boolean = false,
    val canWrite: Boolean = false
)

data class CreateShareLinkResult(
    val id: String? = null,
    val url: String? = null,
    val tokenPrefix: String? = null,
    val label: String? = null,
    val expiresAt: String? = null,
    val includeSubtree: Boolean = false,
    val canWrite: Boolean = false,
    val principalEntityId: String? = null,
    val createdByUserId: String? = null,
    val createdAt: String? = null,
    val useCount: Int = 0,
    val lastUsedAt: String? = null
)

data class ShareLinkListItemDto(
    val id: String? = null,
    val tokenPrefix: String? = null,
    val label: String? = null,
    val expiresAt: String? = null,
    val revokedAt: String? = null,
    val includeSubtree: Boolean = false,
    val canWrite: Boolean = false,
    val principalEntityId: String? = null,
    val createdByUserId: String? = null,
    val createdByDisplayName: String? = null,
    val createdAt: String? = null,
    val useCount: Int = 0,
    val lastUsedAt: String? = null,
    val isLive: Boolean = false
)

data class UpdateShareLinkRequest(
    val shareLinkId: String,
    val label: String? = null,
    val expiresAt: String? = null,
    val neverExpires: Boolean = false
)

data class RevokeShareLinkRequest(val shareLinkId: String)

data class ShareGrantDto(
    val permissionId: String? = null,
    val permissionForId: String? = null,
    val principalKind: String? = null,
    val displayName: String? = null,
    val canWrite: Boolean = false,
    val shareLinkId: String? = null,
    val tokenPrefix: String? = null,
    val label: String? = null
)

data class RemovePermissionRequest(
    val entityId: String,
    val permissionForId: String
)

/** Grantee Leave Shared with me (UX §7b / AT-S46). */
data class LeaveSharedWithMeRequest(val entityId: String)

data class LeaveSharedWithMeResult(
    val entityId: String? = null,
    /** True when a direct personal grant was removed; false when already absent (idempotent). */
    val left: Boolean = true
)

/** E12 owner me-only. */
data class DetachFromMyCloudRequest(val entityId: String)

data class DetachFromMyCloudResult(
    val entityId: String? = null,
    /** Fail-closed default — missing/false must not paint Detach success (AT-SFD-4). */
    val detached: Boolean = false,
    val removedRelationCount: Int = 0,
    val mainParentCleared: Boolean = false
)

/** E12 CanWrite for-all. */
data class DeleteSharedForAllRequest(val entityId: String)

data class DeleteSharedForAllResult(
    val entityId: String? = null,
    val revokedPrincipalCount: Int = 0,
    val deleted: Boolean = true
)

/** Shared by me root (AT-S51 / AT-S52). No raw tokens. */
data class SharedByMeRootDto(
    val entityId: String? = null,
    val entityName: String? = null,
    val peoplePreview: List<SharedByMePrincipalPreviewDto>? = null,
    val peopleMoreCount: Int = 0,
    val liveGuestLinkCount: Int = 0,
    val hasPublicAccess: Boolean = false
)

data class SharedByMePrincipalPreviewDto(
    val principalKind: String? = null,
    val permissionForId: String? = null,
    val displayName: String? = null
)
