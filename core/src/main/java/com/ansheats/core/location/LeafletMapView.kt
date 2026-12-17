package com.ansheats.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Looper
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.ansheats.core.model.PricingAndGeoCalculator
import com.ansheats.core.theme.AnshLeafletBlue
import com.ansheats.core.theme.MonoFontFamily
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class DeviceGpsState(
    val lat: Double = 30.7333,
    val lng: Double = 76.7794,
    val bearing: Double = 0.0,
    val hasFix: Boolean = false,
    val permissionGranted: Boolean = false
)

@Composable
fun rememberDeviceGpsState(active: Boolean = true): Pair<DeviceGpsState, () -> Unit> {
    val context = LocalContext.current
    var gpsState by remember { mutableStateOf(DeviceGpsState()) }

    val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    var permissionGranted by remember { mutableStateOf(hasFine || hasCoarse) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permissionGranted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        gpsState = gpsState.copy(permissionGranted = permissionGranted)
    }

    LaunchedEffect(permissionGranted) {
        gpsState = gpsState.copy(permissionGranted = permissionGranted)
    }

    DisposableEffect(active, permissionGranted) {
        if (!active || !permissionGranted) {
            onDispose {}
        } else {
            val client = try {
                LocationServices.getFusedLocationProviderClient(context)
            } catch (_: Throwable) {
                null
            }
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3000L)
                .setMinUpdateIntervalMillis(1500L)
                .build()
            val callback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    val loc = result.lastLocation ?: return
                    gpsState = DeviceGpsState(
                        lat = loc.latitude,
                        lng = loc.longitude,
                        bearing = loc.bearing.toDouble(),
                        hasFix = true,
                        permissionGranted = true
                    )
                }
            }
            try {
                client?.lastLocation?.addOnSuccessListener { loc ->
                    if (loc != null) {
                        gpsState = DeviceGpsState(
                            lat = loc.latitude,
                            lng = loc.longitude,
                            bearing = loc.bearing.toDouble(),
                            hasFix = true,
                            permissionGranted = true
                        )
                    }
                }
                client?.requestLocationUpdates(request, callback, Looper.getMainLooper())
            } catch (_: Throwable) {
            }
            onDispose {
                try {
                    client?.removeLocationUpdates(callback)
                } catch (_: Throwable) {
                }
            }
        }
    }

    val requestPermission: () -> Unit = {
        permissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }
    return gpsState to requestPermission
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LeafletLiveRouteMap(
    restaurantLat: Double,
    restaurantLng: Double,
    restaurantName: String,
    customerLat: Double,
    customerLng: Double,
    customerName: String,
    riderLat: Double,
    riderLng: Double,
    riderHeading: Double,
    modifier: Modifier = Modifier
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageLoaded by remember { mutableStateOf(false) }

    val distanceToCustomerKm = remember(riderLat, riderLng, customerLat, customerLng) {
        PricingAndGeoCalculator.haversineKm(riderLat, riderLng, customerLat, customerLng)
    }

    val htmlContent = remember {
        """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
          <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
          <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
          <style>
            html, body, #map { margin:0; padding:0; width:100%; height:100%; background:#EEF3F8; font-family: sans-serif; }
            .bike-marker {
              width: 34px; height: 34px; border-radius: 50%;
              background: #1976D2; color: #fff; border: 3px solid #fff;
              display:flex; align-items:center; justify-content:center;
              font-size: 16px; font-weight: bold; box-shadow: 0 2px 8px rgba(0,0,0,0.35);
            }
            .pin-rest { background:#D92B3A; color:#fff; padding:4px 8px; border-radius:12px; font-size:11px; font-weight:700; border:2px solid #fff; white-space:nowrap; }
            .pin-cust { background:#0F766E; color:#fff; padding:4px 8px; border-radius:12px; font-size:11px; font-weight:700; border:2px solid #fff; white-space:nowrap; }
          </style>
        </head>
        <body>
          <div id="map"></div>
          <canvas id="fallbackCanvas" style="display:none;width:100%;height:100%;"></canvas>
          <script>
            var map, restMarker, custMarker, riderMarker, blueLineMain, blueLineRider;
            function initMap(rLat, rLng, rName, cLat, cLng, cName, bLat, bLng, heading) {
              if (typeof L === 'undefined') {
                document.getElementById('map').style.display = 'none';
                var c = document.getElementById('fallbackCanvas');
                c.style.display = 'block';
                drawFallback(rLat, rLng, cLat, cLng, bLat, bLng, heading);
                return;
              }
              if (!map) {
                map = L.map('map', { zoomControl: false }).setView([bLat, bLng], 14);
                L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
                  maxZoom: 19,
                  attribution: 'AnshEats Map'
                }).addTo(map);
                restMarker = L.marker([rLat, rLng], {
                  icon: L.divIcon({ className: '', html: '<div class="pin-rest">Kitchen: ' + rName + '</div>', iconAnchor: [40, 14] })
                }).addTo(map);
                custMarker = L.marker([cLat, cLng], {
                  icon: L.divIcon({ className: '', html: '<div class="pin-cust">Customer</div>', iconAnchor: [32, 14] })
                }).addTo(map);
                riderMarker = L.marker([bLat, bLng], {
                  icon: L.divIcon({ className: '', html: '<div id="bikeRot" class="bike-marker" style="transform:rotate(' + heading + 'deg)">▲</div>', iconSize: [34, 34], iconAnchor: [17, 17] })
                }).addTo(map);
                blueLineMain = L.polyline([[rLat, rLng], [bLat, bLng], [cLat, cLng]], {
                  color: '#1976D2', weight: 5, opacity: 0.9
                }).addTo(map);
                blueLineRider = L.polyline([[bLat, bLng], [cLat, cLng]], {
                  color: '#2563EB', weight: 4, dashArray: '8, 8', opacity: 0.95
                }).addTo(map);
                var bounds = L.latLngBounds([[rLat, rLng], [cLat, cLng], [bLat, bLng]]);
                map.fitBounds(bounds, { padding: [36, 36] });
              } else {
                riderMarker.setLatLng([bLat, bLng]);
                var el = document.getElementById('bikeRot');
                if (el) el.style.transform = 'rotate(' + heading + 'deg)';
                blueLineMain.setLatLngs([[rLat, rLng], [bLat, bLng], [cLat, cLng]]);
                blueLineRider.setLatLngs([[bLat, bLng], [cLat, cLng]]);
              }
            }
            function drawFallback(rLat, rLng, cLat, cLng, bLat, bLng, heading) {
              var c = document.getElementById('fallbackCanvas');
              c.width = c.offsetWidth || 600;
              c.height = c.offsetHeight || 400;
              var ctx = c.getContext('2d');
              ctx.fillStyle = '#EBF3FA';
              ctx.fillRect(0, 0, c.width, c.height);
              ctx.strokeStyle = '#D2E2F0';
              for (var x = 0; x < c.width; x += 36) { ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, c.height); ctx.stroke(); }
              for (var y = 0; y < c.height; y += 36) { ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(c.width, y); ctx.stroke(); }
              var lats = [rLat, cLat, bLat], lngs = [rLng, cLng, bLng];
              var minLat = Math.min.apply(null, lats) - 0.005, maxLat = Math.max.apply(null, lats) + 0.005;
              var minLng = Math.min.apply(null, lngs) - 0.005, maxLng = Math.max.apply(null, lngs) + 0.005;
              function px(lat, lng) {
                var x = ((lng - minLng) / (maxLng - minLng || 0.01)) * (c.width - 80) + 40;
                var y = c.height - (((lat - minLat) / (maxLat - minLat || 0.01)) * (c.height - 80) + 40);
                return [x, y];
              }
              var pR = px(rLat, rLng), pC = px(cLat, cLng), pB = px(bLat, bLng);
              ctx.strokeStyle = '#1976D2'; ctx.lineWidth = 5;
              ctx.beginPath(); ctx.moveTo(pR[0], pR[1]); ctx.lineTo(pB[0], pB[1]); ctx.lineTo(pC[0], pC[1]); ctx.stroke();
              ctx.fillStyle = '#D92B3A'; ctx.beginPath(); ctx.arc(pR[0], pR[1], 10, 0, Math.PI*2); ctx.fill();
              ctx.fillStyle = '#0F766E'; ctx.beginPath(); ctx.arc(pC[0], pC[1], 10, 0, Math.PI*2); ctx.fill();
              ctx.save(); ctx.translate(pB[0], pB[1]); ctx.rotate(heading * Math.PI / 180);
              ctx.fillStyle = '#1976D2'; ctx.beginPath(); ctx.moveTo(0, -14); ctx.lineTo(10, 10); ctx.lineTo(-10, 10); ctx.closePath(); ctx.fill();
              ctx.restore();
            }
          </script>
        </body>
        </html>
        """.trimIndent()
    }

    LaunchedEffect(pageLoaded, restaurantLat, restaurantLng, customerLat, customerLng, riderLat, riderLng, riderHeading) {
        if (pageLoaded) {
            val safeRest = restaurantName.replace("'", "\\'")
            val safeCust = customerName.replace("'", "\\'")
            webViewRef?.evaluateJavascript(
                "initMap($restaurantLat, $restaurantLng, '$safeRest', $customerLat, $customerLng, '$safeCust', $riderLat, $riderLng, $riderHeading);",
                null
            )
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                pageLoaded = true
                            }
                        }
                        loadDataWithBaseURL("https://unpkg.com/", htmlContent, "text/html", "UTF-8", null)
                        webViewRef = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            Surface(
                color = AnshLeafletBlue.copy(alpha = 0.92f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.GpsFixed, contentDescription = "Live route", tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Leaflet Blue Route • ${distanceToCustomerKm} km left • ${riderHeading.toInt()}°",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily
                    )
                }
            }
        }
    }
}

@Composable
fun ManualBikeSteeringControl(
    headingDegrees: Double,
    onHeadingChanged: (Double) -> Unit,
    onAdvanceBikeStep: (Double) -> Unit,
    modifier: Modifier = Modifier
) {
    var currentAngle by remember(headingDegrees) { mutableDoubleStateOf(headingDegrees) }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Manual Bike Steering (Angle Only • Left / Right / U-Turn)",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Heading: ${((currentAngle % 360 + 360) % 360).toInt()}° (Speed steady • Steering rotates bike angle only)",
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = MonoFontFamily
            )
            Spacer(Modifier.height(12.dp))

            // Interactive Steering Wheel
            Box(
                modifier = Modifier
                    .size(150.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val rad = atan2(change.position.y - cy, change.position.x - cx)
                            val deg = (Math.toDegrees(rad.toDouble()) + 90.0 + 360.0) % 360.0
                            currentAngle = deg
                            onHeadingChanged(deg)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val primaryColor = MaterialTheme.colorScheme.primary
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val radius = size.minDimension / 2f - 14f
                    drawCircle(
                        color = primaryColor,
                        radius = radius,
                        style = Stroke(width = 14f)
                    )
                    val angleRad = Math.toRadians(currentAngle - 90.0)
                    val end = Offset(
                        x = center.x + (radius * cos(angleRad)).toFloat(),
                        y = center.y + (radius * sin(angleRad)).toFloat()
                    )
                    drawLine(
                        color = AnshLeafletBlue,
                        start = center,
                        end = end,
                        strokeWidth = 10f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = primaryColor, radius = 14f, center = center)
                    drawCircle(color = AnshLeafletBlue, radius = 10f, center = end)
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        val next = (currentAngle - 20.0 + 360.0) % 360.0
                        currentAngle = next
                        onHeadingChanged(next)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("steer_left_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = "Steer Left")
                    Spacer(Modifier.width(4.dp))
                    Text("Left")
                }

                Button(
                    onClick = {
                        val uturn = (currentAngle + 180.0) % 360.0
                        currentAngle = uturn
                        onHeadingChanged(uturn)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary, contentColor = Color.Black),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("steer_uturn_button")
                ) {
                    Icon(Icons.Filled.UTurnLeft, contentDescription = "U-Turn 180")
                    Spacer(Modifier.width(4.dp))
                    Text("U-Turn", fontWeight = FontWeight.Bold)
                }

                FilledTonalButton(
                    onClick = {
                        val next = (currentAngle + 20.0) % 360.0
                        currentAngle = next
                        onHeadingChanged(next)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("steer_right_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Steer Right")
                    Spacer(Modifier.width(4.dp))
                    Text("Right")
                }
            }

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { onAdvanceBikeStep(currentAngle) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("drive_bike_forward_button")
            ) {
                Text("Ride Forward Along ${currentAngle.toInt()}° Angle")
            }
        }
    }
}
