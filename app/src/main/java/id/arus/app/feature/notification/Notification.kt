package id.arus.app.feature.notification

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.arus.app.core.network.ApiEnvelope
import id.arus.app.core.network.BasicApiBody
import id.arus.app.core.network.CodeAsStringSerializer
import id.arus.app.core.network.unwrap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

// Notifications (web: arus_ui_new src/features/notification).

object NotificationEndpoints {
    const val LIST = "api/v1/notification"

    /** Sets read_at for one notification (ApiNotificationController@updateReadNotification). */
    const val MARK_AS_READ = "api/v1/notification/{id}"

    /** Registers the device's FCM token for push notifications. */
    const val SEND_FIREBASE_TOKEN = "api/v1/notification/send-token-firebase"
}

/** web: sendFirebaseToken, which sends type_device "web". */
@Serializable
data class SendTokenBody(
    val token: String,
    @SerialName("type_device") val typeDevice: String = "android",
)

@Serializable
data class NotificationData(
    @SerialName("transaction_id") val transactionId: String? = null,
    val title: String? = null,
    val body: String? = null,
    val image: String? = null,
)

/** A row as the backend sends it (ApiNotificationController). */
@Serializable
data class NotificationApiItem(
    val id: String? = null,
    /** Transaction id the notification is about; may be null. */
    val subject: String? = null,
    /** Category, e.g. "ewa"; may be null. */
    @SerialName("subject_type") val subjectType: String? = null,
    val data: NotificationData? = null,
    /** "read" or "unread". */
    val read: String = "unread",
    val date: String = "",
)

@Serializable
data class NotificationListApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    val payload: List<NotificationApiItem>? = null,
    @SerialName("current_page") val currentPage: Int? = null,
    @SerialName("total_page") val totalPage: Int? = null,
    @SerialName("count_unread") val countUnread: Int? = null,
) : ApiEnvelope

/** A notification as the app shows it (web: Notification). */
data class AppNotification(
    val id: String?,
    /** Transaction the notification links to; null opens the history. */
    val transactionId: String?,
    val category: String?,
    val read: Boolean,
    val date: String,
    /** Null when the backend sends none: the screen shows the bell. */
    val image: String?,
    val title: String,
    val body: String,
)

data class NotificationPage(
    val items: List<AppNotification>,
    val currentPage: Int,
    val totalPage: Int,
    val unreadCount: Int,
)

/** web: toNotification; an empty string counts as missing, as with the web's `||`. */
fun NotificationApiItem.toAppNotification(): AppNotification {
    val subject = subject?.ifEmpty { null }
    return AppNotification(
        id = id,
        transactionId = subject,
        category = subjectType?.ifEmpty { null },
        read = read == "read",
        date = date,
        image = data?.image?.ifEmpty { null },
        title = data?.title?.ifEmpty { null } ?: subject ?: DEFAULT_TITLE,
        body = data?.body.orEmpty(),
    )
}

private const val DEFAULT_TITLE = "Notifikasi"

interface NotificationApi {
    @GET(NotificationEndpoints.LIST)
    suspend fun list(@Query("page") page: Int): Response<NotificationListApiBody>

    @POST(NotificationEndpoints.MARK_AS_READ)
    suspend fun markAsRead(@Path("id") id: String): Response<BasicApiBody>

    @POST(NotificationEndpoints.SEND_FIREBASE_TOKEN)
    suspend fun sendFirebaseToken(@Body body: SendTokenBody): Response<BasicApiBody>
}

@Singleton
class NotificationService @Inject constructor(private val api: NotificationApi) {

    /** web: notificationService.getList. */
    suspend fun getList(page: Int): NotificationPage {
        val body = unwrap(LIST_ERROR) { api.list(page) }
        return NotificationPage(
            items = body.payload.orEmpty().map { it.toAppNotification() },
            currentPage = body.currentPage ?: page,
            totalPage = body.totalPage ?: 0,
            unreadCount = body.countUnread ?: 0,
        )
    }

    /** The backend has no count-only endpoint: count_unread comes with page 1. */
    suspend fun getUnreadCount(): Int = getList(1).unreadCount

    suspend fun markAsRead(id: String) {
        unwrap("Gagal menandai notifikasi") { api.markAsRead(id) }
    }

    suspend fun sendFirebaseToken(token: String) {
        unwrap("Gagal mengirim Firebase token") { api.sendFirebaseToken(SendTokenBody(token)) }
    }

    companion object {
        const val LIST_ERROR = "Gagal mengambil notifikasi"
    }
}

@Module
@InstallIn(SingletonComponent::class)
object NotificationModule {
    @Provides
    @Singleton
    fun notificationApi(retrofit: Retrofit): NotificationApi = retrofit.create(NotificationApi::class.java)
}
