package site.amdsystem.weather

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

data class DailyForecast(
    val date: String,
    val weatherCode: Int,
    val maxTemp: Double,
    val minTemp: Double
)

class WeatherViewModel : ViewModel() {
    private val client = HttpClient(Android)
    var cityNameDisplay by mutableStateOf("Đang xác định vị trí")
        private set
    var cityInputText by mutableStateOf("")
    var isSearching by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var temperature by mutableStateOf<Double?>(null)
        private set
    var windSpeed by mutableStateOf<Double?>(null)
        private set
    var weatherCode by mutableStateOf<Int?>(null)
        private set
    var dailyForecastList by mutableStateOf<List<DailyForecast>>(emptyList())
        private set
    fun onCityInputChange(newText: String) {
        cityInputText = newText
    }
    fun fetchWeatherFromInput() {
        if (cityInputText.isNotBlank()) {
            val input = cityInputText.trim()
            cityInputText = ""
            fetchWeatherForCity(input)
        }
    }
    fun fetchWeatherByCoordinates(lat: Double, lon: Double) {
        isSearching = true
        errorMessage = null
        cityNameDisplay = "Vị trí hiện tại"
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val hasData = withTimeoutOrNull(8000L) {
                    val weatherUrl = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current_weather=true&daily=weathercode,temperature_2m_max,temperature_2m_min&timezone=auto"
                    val weatherResponse = client.get(weatherUrl).bodyAsText()
                    parseWeatherData(weatherResponse, isGps = true, fallbackName = "")
                    true
                }
                if (hasData == null) {
                    withContext(Dispatchers.Main) {
                        errorMessage = "Không thể tải dữ liệu!"
                        isSearching = false
                    }
                }
            }
            catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    errorMessage = "Lỗi GPS: ${e.localizedMessage}"
                    isSearching = false
                }
            }
        }
    }
    private fun fetchWeatherForCity(targetCity: String) {
        isSearching = true
        errorMessage = null
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val hasData = withTimeoutOrNull(8000L) {
                    val noAccentCity = removeAccent(targetCity)
                    val encodedCity = java.net.URLEncoder.encode(noAccentCity, "UTF-8")
                    val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=$encodedCity&count=1&language=en&format=json"
                    val geoResponse = client.get(geoUrl).bodyAsText()
                    val geoJson = JSONObject(geoResponse)
                    if (geoJson.has("results")) {
                        val resultObj = geoJson.getJSONArray("results").getJSONObject(0)
                        val lat = resultObj.getDouble("latitude")
                        val lon = resultObj.getDouble("longitude")
                        val officialName = resultObj.getString("name")
                        val weatherUrl = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current_weather=true&daily=weathercode,temperature_2m_max,temperature_2m_min&timezone=auto"
                        val weatherResponse = client.get(weatherUrl).bodyAsText()
                        parseWeatherData(weatherResponse, isGps = false, fallbackName = officialName)
                    }
                    else {
                        withContext(Dispatchers.Main) {
                            errorMessage = "Không tìm thấy địa danh: $targetCity"
                            isSearching = false
                        }
                    }
                    true
                }
                if (hasData == null) {
                    withContext(Dispatchers.Main) {
                        errorMessage = "Không tải được dữ liệu!"
                        isSearching = false
                    }
                }
            }
            catch (e: Throwable) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    errorMessage = "Lỗi kết nối: ${e.localizedMessage}"
                    isSearching = false
                }
            }
        }
    }
    private suspend fun parseWeatherData(jsonString: String, isGps: Boolean, fallbackName: String) {
        val weatherJson = JSONObject(jsonString)
        val currentWeather = weatherJson.getJSONObject("current_weather")
        val tempVal = currentWeather.getDouble("temperature")
        val windVal = currentWeather.getDouble("windspeed")
        val codeVal = currentWeather.getInt("weathercode")
        val dailyJson = weatherJson.getJSONObject("daily")
        val timeArray = dailyJson.getJSONArray("time")
        val codeArray = dailyJson.getJSONArray("weathercode")
        val maxTempArray = dailyJson.getJSONArray("temperature_2m_max")
        val minTempArray = dailyJson.getJSONArray("temperature_2m_min")
        val forecastAccumulator = mutableListOf<DailyForecast>()
        for (i in 0 until timeArray.length()) {
            val rawDate = timeArray.getString(i)
            val formattedDate = formatDateString(rawDate)
            forecastAccumulator.add(
                DailyForecast(
                    date = formattedDate,
                    weatherCode = codeArray.getInt(i),
                    maxTemp = maxTempArray.getDouble(i),
                    minTemp = minTempArray.getDouble(i)
                )
            )
        }
        withContext(Dispatchers.Main) {
            if (!isGps) {
                cityNameDisplay = fallbackName
            }
            temperature = tempVal
            windSpeed = windVal
            weatherCode = codeVal
            dailyForecastList = forecastAccumulator
            isSearching = false
        }
    }
    private fun formatDateString(rawDate: String): String {
        return try {
            val inputFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            val outputFormat = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
            val date = inputFormat.parse(rawDate)
            if (date != null) outputFormat.format(date) else rawDate
        }
        catch (e: Exception) {
            rawDate
        }
    }
    private fun removeAccent(s: String): String {
        val uppercase = "AÁÀẢÃẠÂẤẦẨẪẬĂẮẰẲẴẶEÉÈẺẼẸÊẾỀỂỄỆIÍÌỈĨỊOÓÒỎÕỌÔỐỒỔỖỘƠỚỜỞỠỢUÚÙỦŨỤƯỨỪỬỮỰYÝỲỶỸYĐ"
        val lowercase = "aáàảãạâấẦẩẫậăắằẳẵặeéèẻẽẹêếềểễệiíìỉĩịoóòỏõọôốồổỗộơớờởỡợuúùủũụưứừửữựyýỳỷỹyđ"
        val noAccent  = "aaaaaaaaaaaaaaaaaeeeeeeeeeeeiiiiiiooooooooooooooooouuuuuuuuuuuyyyyyd"
        val sb = java.lang.StringBuilder()
        for (char in s) {
            val lowerIdx = lowercase.indexOf(char)
            if (lowerIdx != -1) { sb.append(noAccent[lowerIdx]); continue }
            val upperIdx = uppercase.indexOf(char)
            if (upperIdx != -1) { sb.append(noAccent[upperIdx].uppercaseChar()); continue }
            sb.append(char)
        }
        return sb.toString()
    }
}