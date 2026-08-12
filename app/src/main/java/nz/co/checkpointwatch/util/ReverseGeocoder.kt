package nz.co.checkpointwatch.util

import android.content.Context
import android.location.Geocoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Utility class for reverse geocoding coordinates to addresses.
 */
object ReverseGeocoder {
    
    /**
     * Converts latitude/longitude to a human-readable address.
     * Returns null if geocoding fails or no address is found.
     */
    suspend fun getAddressFromCoordinates(
        context: Context,
        latitude: Double,
        longitude: Double
    ): String? = withContext(Dispatchers.IO) {
        try {
            val geocoder = Geocoder(context, Locale.getDefault())
            val addresses = geocoder.getFromLocation(latitude, longitude, 1)
            
            if (!addresses.isNullOrEmpty()) {
                val address = addresses[0]
                
                // Build a readable address string
                val addressParts = mutableListOf<String>()
                
                // Add street address if available
                address.getAddressLine(0)?.takeIf { it.isNotBlank() }?.let { addressParts.add(it) }
                
                // Add locality (city/town) if different from street address
                address.locality?.takeIf { 
                    it.isNotBlank() && !addressParts.any { part -> part.contains(it) } 
                }?.let { addressParts.add(it) }
                
                // Add administrative area (state/province) if different
                address.adminArea?.takeIf { 
                    it.isNotBlank() && !addressParts.any { part -> part.contains(it) } 
                }?.let { addressParts.add(it) }
                
                // Add country if different
                address.countryName?.takeIf { 
                    it.isNotBlank() && !addressParts.any { part -> part.contains(it) } 
                }?.let { addressParts.add(it) }
                
                addressParts.joinToString(", ").ifBlank { null }
            } else {
                null
            }
        } catch (e: Exception) {
            android.util.Log.e("ReverseGeocoder", "Failed to geocode coordinates: ${e.message}", e)
            null
        }
    }
}