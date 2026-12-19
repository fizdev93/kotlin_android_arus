package id.arus.app.feature.verification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.arus.app.core.network.ApiError
import id.arus.app.core.session.SessionStore
import id.arus.app.feature.account.SARIDANA_GATEWAY
import id.arus.app.feature.verification.RegistrationInfoUiState.Field
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive

data class RegistrationInfoUiState(
    val email: String = "",
    val gender: String = "",
    val placeOfBirth: String = "",
    val birthDate: LocalDate? = null,
    val education: JsonPrimitive? = null,
    val motherName: String = "",
    /** Education and mother's name are asked only of Saridana users. */
    val isSaridana: Boolean = false,
    val educationOptions: List<EducationOption> = emptyList(),
    val educationLoading: Boolean = false,
    val errors: Map<Field, String> = emptyMap(),
    val saving: Boolean = false,
    /** One-off message (the web's toast); cleared by [RegistrationInfoViewModel.onNoticeShown]. */
    val notice: String? = null,
) {
    enum class Field { Email, Gender, PlaceOfBirth, BirthDate, Education, MotherName }
}

/** Verification step 1 (web: src/pages/verification/RegistrationInfo). */
@HiltViewModel
class RegistrationInfoViewModel @Inject constructor(
    private val verificationService: VerificationService,
    private val sessionStore: SessionStore,
) : ViewModel() {

    private val uiState = MutableStateFlow(RegistrationInfoUiState())
    val state: StateFlow<RegistrationInfoUiState> = uiState.asStateFlow()

    private val savedEvents = Channel<Unit>(Channel.CONFLATED)

    /** The data is saved: go on to the address. */
    val saved: Flow<Unit> = savedEvents.receiveAsFlow()

    init {
        viewModelScope.launch {
            val isSaridana = sessionStore.session.first().paymentGateway == SARIDANA_GATEWAY
            uiState.update { it.copy(isSaridana = isSaridana) }
            if (isSaridana) loadEducationOptions()
        }
        viewModelScope.launch { prefill() }
    }

    fun onEmailChange(value: String) = edit(Field.Email) { it.copy(email = value.trim()) }
    fun onGenderChange(value: String) = edit(Field.Gender) { it.copy(gender = value) }
    fun onPlaceOfBirthChange(value: String) = edit(Field.PlaceOfBirth) { it.copy(placeOfBirth = value) }
    fun onBirthDateChange(value: LocalDate) = edit(Field.BirthDate) { it.copy(birthDate = value) }
    fun onEducationChange(value: JsonPrimitive) = edit(Field.Education) { it.copy(education = value) }
    fun onMotherNameChange(value: String) = edit(Field.MotherName) { it.copy(motherName = value) }

    fun onNoticeShown() = uiState.update { it.copy(notice = null) }

    fun submit() {
        val current = uiState.value
        if (current.saving) return
        val errors = validate(current)
        if (errors.isNotEmpty()) {
            uiState.update { it.copy(errors = errors) }
            return
        }
        uiState.update { it.copy(saving = true, errors = emptyMap()) }
        viewModelScope.launch {
            // Checked on submit as on the web; a failed check does not block the user.
            val taken = try {
                verificationService.isEmailTaken(current.email)
            } catch (e: ApiError) {
                false
            }
            if (taken) {
                uiState.update { it.copy(saving = false, errors = mapOf(Field.Email to EMAIL_TAKEN)) }
                return@launch
            }
            try {
                verificationService.saveUserInfo(
                    UserInfo(
                        email = current.email,
                        gender = current.gender,
                        placeOfBirth = current.placeOfBirth.trim(),
                        birthDate = current.birthDate.toString(),
                        education = current.education,
                        motherName = current.motherName.trim(),
                    ),
                    withSaridanaFields = current.isSaridana,
                )
            } catch (e: ApiError) {
                uiState.update { it.copy(saving = false, notice = e.message) }
                return@launch
            }
            uiState.update { it.copy(saving = false) }
            savedEvents.send(Unit)
        }
    }

    private suspend fun prefill() {
        val saved = try {
            verificationService.getUserInfo()
        } catch (e: ApiError) {
            return // As on the web: an empty form, the user fills it in.
        }
        if (saved.birthDate.isEmpty() && saved.email.isEmpty()) return
        uiState.update { state ->
            state.copy(
                // Keep whatever the user typed while the request was running.
                email = state.email.ifEmpty { saved.email },
                gender = state.gender.ifEmpty { saved.gender },
                placeOfBirth = state.placeOfBirth.ifEmpty { saved.placeOfBirth },
                birthDate = state.birthDate ?: saved.birthDate.toLocalDateOrNull(),
                education = state.education ?: saved.education,
                motherName = state.motherName.ifEmpty { saved.motherName },
            )
        }
    }

    private suspend fun loadEducationOptions() {
        uiState.update { it.copy(educationLoading = true) }
        val options = try {
            verificationService.getEducationOptions()
        } catch (e: ApiError) {
            emptyList()
        }
        uiState.update { it.copy(educationOptions = options, educationLoading = false) }
    }

    private fun validate(state: RegistrationInfoUiState): Map<Field, String> = buildMap {
        when {
            state.email.isEmpty() -> put(Field.Email, EMAIL_REQUIRED)
            !EMAIL_PATTERN.matches(state.email) -> put(Field.Email, EMAIL_INVALID)
        }
        if (state.gender.isEmpty()) put(Field.Gender, GENDER_REQUIRED)
        if (state.placeOfBirth.isBlank()) put(Field.PlaceOfBirth, REQUIRED)
        if (state.birthDate == null) put(Field.BirthDate, REQUIRED)
        if (state.isSaridana) {
            if (state.education == null) put(Field.Education, EDUCATION_REQUIRED)
            if (state.motherName.isBlank()) put(Field.MotherName, MOTHER_NAME_REQUIRED)
        }
    }

    private inline fun edit(field: Field, crossinline change: (RegistrationInfoUiState) -> RegistrationInfoUiState) {
        uiState.update { change(it).copy(errors = it.errors - field) }
    }

    private fun String.toLocalDateOrNull(): LocalDate? =
        try {
            LocalDate.parse(this)
        } catch (e: DateTimeParseException) {
            null
        }

    companion object {
        const val GENDER_MALE = "Laki - laki"
        const val GENDER_FEMALE = "Perempuan"

        const val EMAIL_REQUIRED = "Email tidak boleh kosong"
        const val EMAIL_INVALID = "Email tidak valid"
        const val EMAIL_TAKEN = "Email sudah digunakan"
        const val GENDER_REQUIRED = "Pilih jenis kelamin"
        const val REQUIRED = "Wajib diisi"
        const val EDUCATION_REQUIRED = "Pendidikan terakhir tidak boleh kosong"
        const val MOTHER_NAME_REQUIRED = "Nama ibu kandung tidak boleh kosong"

        private val EMAIL_PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}
