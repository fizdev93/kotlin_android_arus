package id.arus.app.feature.address.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.AutocompletePrediction
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.google.android.libraries.places.api.net.FindAutocompletePredictionsRequest
import com.google.android.libraries.places.api.net.PlacesClient
import com.google.maps.android.compose.CameraMoveStartedReason
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberMarkerState
import id.arus.app.BuildConfig
import id.arus.app.feature.account.ui.GhostButton
import id.arus.app.feature.address.MapPoint
import id.arus.app.feature.verification.ui.AntTextField
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The "Lokasi" sheet (web: AddressForm's map Drawer with PlaceAutocomplete and GoogleMapComponent):
 * a search box, the map with a pin that follows the map centre, the address of the pin and
 * "Gunakan Lokasi".
 */
@Composable
fun MapPickerSheet(
    center: MapPoint,
    formattedAddress: String,
    onPoint: (point: MapPoint, formattedAddress: String?) -> Unit,
    onUseLocation: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Drawn over the form rather than in a Dialog window, so it covers the whole screen
    // edge to edge; Back closes it like the drawer's close button.
    BackHandler(onBack = onDismiss)
    Box(Modifier.fillMaxSize()) {
        Surface(color = Color.White, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Lokasi", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Gray900, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Tutup", tint = Gray500)
                    }
                }
                HorizontalDivider(color = Gray100)

                if (BuildConfig.MAPS_API_KEY.isBlank()) {
                    // web: loadError → "Map gagal dimuat."
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Map gagal dimuat.", color = Gray500)
                    }
                } else {
                    MapWithSearch(center, onPoint, Modifier.weight(1f))
                }

                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Color.White)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
                ) {
                    if (formattedAddress.isNotBlank()) {
                        Text(
                            formattedAddress,
                            fontSize = 13.sp,
                            lineHeight = 21.sp,
                            color = Gray600,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                        )
                    }
                    GhostButton("Gunakan Lokasi", loading = false, onClick = onUseLocation)
                }
            }
        }
    }
}

@Composable
private fun MapWithSearch(center: MapPoint, onPoint: (MapPoint, String?) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val placesClient = remember { createPlacesClient(context) }
    val sessionToken = remember { AutocompleteSessionToken.newInstance() }
    val onPointNow by rememberUpdatedState(onPoint)

    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(center.lat, center.lng), MAP_ZOOM)
    }
    val markerState = rememberMarkerState(position = LatLng(center.lat, center.lng))

    var query by remember { mutableStateOf("") }
    var predictions by remember { mutableStateOf<List<AutocompletePrediction>>(emptyList()) }

    // The pin follows the map centre once it stops (web: onDragEnd → marker, translateAddress).
    LaunchedEffect(cameraState) {
        snapshotFlow { cameraState.isMoving }
            .distinctUntilChanged()
            .filter { moving -> !moving }
            .collect {
                val target = cameraState.position.target
                markerState.position = target
                val point = MapPoint(target.latitude, target.longitude)
                onPointNow(point, null)
                onPointNow(point, reverseGeocode(context, point))
            }
    }
    // web: dragging the map clears the search box.
    LaunchedEffect(cameraState) {
        snapshotFlow { cameraState.isMoving && cameraState.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE }
            .distinctUntilChanged()
            .filter { it }
            .collect {
                query = ""
                predictions = emptyList()
            }
    }
    // Suggestions while typing (web: places.Autocomplete, Indonesia only).
    LaunchedEffect(query) {
        if (placesClient == null || query.isBlank()) {
            predictions = emptyList()
            return@LaunchedEffect
        }
        delay(SEARCH_DEBOUNCE_MS)
        predictions = try {
            val request = FindAutocompletePredictionsRequest.builder()
                .setQuery(query)
                .setCountries("ID")
                .setSessionToken(sessionToken)
                .build()
            placesClient.findAutocompletePredictions(request).await().autocompletePredictions
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    Column(modifier.fillMaxWidth()) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            AntTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Cari alamat",
                isError = false,
                leadingIcon = Icons.Filled.Search,
            )
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraState,
                properties = MapProperties(),
                uiSettings = MapUiSettings(mapToolbarEnabled = false, zoomControlsEnabled = false),
            ) {
                Marker(state = markerState)
            }
            if (predictions.isNotEmpty()) {
                Surface(
                    color = Color.White,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                ) {
                    LazyColumn {
                        items(predictions, key = { it.placeId }) { prediction ->
                            Text(
                                prediction.getFullText(null).toString(),
                                fontSize = 14.sp,
                                color = Gray900,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val client = placesClient ?: return@clickable
                                        query = prediction.getPrimaryText(null).toString()
                                        predictions = emptyList()
                                        scope.launch {
                                            val place = fetchPlace(client, prediction.placeId, sessionToken) ?: return@launch
                                            val latLng = place.latLng ?: return@launch
                                            cameraState.animate(CameraUpdateFactory.newLatLngZoom(latLng, MAP_ZOOM))
                                            markerState.position = latLng
                                            onPointNow(MapPoint(latLng.latitude, latLng.longitude), place.address)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                            )
                            HorizontalDivider(color = Gray100)
                        }
                    }
                }
            }
        }
    }
}

/**
 * "Gunakan lokasi anda saat ini" (web: getPosition): asks for the location permission, then
 * the current position. Returns a function that starts it.
 */
@Composable
fun rememberCurrentLocation(onFound: (MapPoint) -> Unit, onUnavailable: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val onFoundNow by rememberUpdatedState(onFound)
    val onUnavailableNow by rememberUpdatedState(onUnavailable)

    val locate: () -> Unit = {
        scope.launch {
            val point = currentLocation(context)
            if (point != null) onFoundNow(point) else onUnavailableNow()
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) locate() else onUnavailableNow()
    }
    return {
        if (hasLocationPermission(context)) {
            locate()
        } else {
            launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }
}

private fun hasLocationPermission(context: Context): Boolean =
    listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

@SuppressLint("MissingPermission") // Checked first.
private suspend fun currentLocation(context: Context): MapPoint? {
    if (!hasLocationPermission(context)) return null
    val client = LocationServices.getFusedLocationProviderClient(context)
    return try {
        val location = withTimeoutOrNull(LOCATION_TIMEOUT_MS) {
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await()
        } ?: client.lastLocation.await()
        location?.let { MapPoint(it.latitude, it.longitude) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

private fun createPlacesClient(context: Context): PlacesClient? {
    val key = BuildConfig.MAPS_API_KEY
    if (key.isBlank()) return null
    return try {
        if (!Places.isInitialized()) Places.initializeWithNewPlacesApiEnabled(context.applicationContext, key)
        Places.createClient(context)
    } catch (e: Exception) {
        null
    }
}

@Suppress("DEPRECATION") // LAT_LNG / ADDRESS work on every Places SDK 4.x version.
private suspend fun fetchPlace(client: PlacesClient, placeId: String, token: AutocompleteSessionToken): Place? =
    try {
        val request = FetchPlaceRequest.builder(placeId, listOf(Place.Field.LAT_LNG, Place.Field.ADDRESS))
            .setSessionToken(token)
            .build()
        client.fetchPlace(request).await().place
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

/**
 * The address text of a point, built like the web's translateAddress: street (with " No. "),
 * kecamatan, city, province, country, postal code. Null when the geocoder has nothing.
 */
@Suppress("DEPRECATION") // The listener form needs API 33; this runs off the main thread.
private suspend fun reverseGeocode(context: Context, point: MapPoint): String? = withContext(Dispatchers.IO) {
    if (!Geocoder.isPresent()) return@withContext null
    val address: Address = try {
        Geocoder(context, Locale("id", "ID")).getFromLocation(point.lat, point.lng, 1)?.firstOrNull()
    } catch (e: Exception) {
        null
    } ?: return@withContext null
    val street = listOfNotNull(
        address.thoroughfare,
        address.subThoroughfare?.let { "No. $it" },
    ).joinToString(" ")
    val parts = listOf(street, address.locality, address.subAdminArea, address.adminArea, address.countryName, address.postalCode)
        .filter { !it.isNullOrBlank() }
    parts.joinToString(", ").ifBlank { address.getAddressLine(0) }
}

private const val MAP_ZOOM = 18f
private const val SEARCH_DEBOUNCE_MS = 300L
private const val LOCATION_TIMEOUT_MS = 10_000L

private val Gray100 = Color(0xFFF3F4F6)
private val Gray500 = Color(0xFF6B7280)
private val Gray600 = Color(0xFF4B5563)
private val Gray900 = Color(0xFF111827)
