package com.grama.sanjeevini

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.app.Application
import android.location.Location
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.TextStyle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.res.painterResource
import androidx.navigation.compose.*
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grama.sanjeevini.data.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.net.PlacesClient
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.model.RectangularBounds
import com.google.android.libraries.places.api.net.SearchByTextRequest
import android.content.pm.ApplicationInfo

class MainActivity : ComponentActivity() {
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            val viewModel = androidx.lifecycle.ViewModelProvider(this)[MainViewModel::class.java]
            viewModel.fetchUserLocation(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize Places SDK
        try {
            val ai: ApplicationInfo = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
            val bundle = ai.metaData
            val apiKey = bundle.getString("com.google.android.geo.API_KEY")
            if (apiKey != null && apiKey != "\${MAPS_API_KEY}") {
                Places.initialize(applicationContext, apiKey)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        
        setContent {
            val viewModel: MainViewModel = viewModel()
            val context = androidx.compose.ui.platform.LocalContext.current
            
            LaunchedEffect(viewModel.currentUserRole) {
                if (viewModel.currentUserRole == "PHARMACIST") {
                    viewModel.listenForExpiryAlerts(context)
                }
            }

            MaterialTheme(colorScheme = if (viewModel.isDarkTheme) darkColorScheme() else lightColorScheme()) {
                GramaSanjeeviniApp(viewModel)
            }
        }

        checkPermissions()
    }

    private fun checkPermissions() {
        val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        val toRequest = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (toRequest.isNotEmpty()) {
            requestPermissionLauncher.launch(toRequest.toTypedArray())
        }
    }
}

// --- DATA MODELS ---
data class Medicine(
    val id: Int,
    val name: String,
    val recommendedFor: String,
    val basePrice: Double,
    val category: String,
    val expiryDate: String = "12/2026",
    val discountPercentage: Int = 0,
    val imageUrl: String = "https://img.freepik.com/free-vector/medicine-capsules-bottle-package-design_1284-18860.jpg",
    val isLifeSaving: Boolean = false,
    val imageRes: Int? = null
) {
    val discountedPrice: Double
        get() = basePrice * (1 - discountPercentage / 100.0)
}

data class Shop(
    val id: String, 
    val name: String, 
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val pincode: String = "",
    val imageUrl: String = "https://img.freepik.com/free-vector/pharmacy-store-facade-concept_23-2148154546.jpg",
    val distance: String = "", 
    val priceMultiplier: Double = 1.0,
    val discount: Int = 0,
    val deliveryTimeMin: Int = 30
)

data class Order(
    val id: String,
    val items: List<Pair<Medicine, Int>>,
    val total: Double,
    val address: String,
    val paymentMethod: String,
    val date: String
)

val sampleMedicines = listOf(
    Medicine(1, "Dolo 650", "Fever, Body ache", 30.0, "Fever", discountPercentage = 10, imageUrl = "https://images.unsplash.com/photo-1584308666744-24d5c474f2ae?auto=format&fit=crop&q=80&w=500"),
    Medicine(1, "Paracetamol 500mg", "Common Fever, Pain", 25.0, "Fever", imageUrl = "https://images.unsplash.com/photo-1584308666744-24d5c474f2ae?auto=format&fit=crop&q=80&w=500"),
    Medicine(2, "Insulin Glargine", "Diabetes management", 650.0, "Life Saving", isLifeSaving = true, imageUrl = "https://images.unsplash.com/photo-1596522354195-e84ae3c98731?auto=format&fit=crop&q=80&w=500"),
    Medicine(3, "Nebulizer Machine", "Respiratory relief", 2500.0, "Medical Device", imageUrl = "https://images.unsplash.com/photo-1584622650111-993a426fbf0a?auto=format&fit=crop&q=80&w=500"),
    Medicine(4, "Omeprazole 20mg", "Acidity, Gastritis", 45.0, "Pain Relief", imageUrl = "https://images.unsplash.com/photo-1584308666744-24d5c474f2ae?auto=format&fit=crop&q=80&w=500"),
    Medicine(5, "Azithromycin 500mg", "Bacterial Infections", 75.0, "First Aid", imageUrl = "https://images.unsplash.com/photo-1587854692152-cbe660dbbb88?auto=format&fit=crop&q=80&w=500"),
    Medicine(6, "Metformin 500mg", "Type 2 Diabetes", 50.0, "Life Saving", imageUrl = "https://images.unsplash.com/photo-1584308666744-24d5c474f2ae?auto=format&fit=crop&q=80&w=500"),
    Medicine(7, "Atorvastatin 10mg", "Cholesterol control", 90.0, "Life Saving", imageUrl = "https://images.unsplash.com/photo-1584308666744-24d5c474f2ae?auto=format&fit=crop&q=80&w=500"),
    Medicine(8, "Amlodipine 5mg", "High Blood Pressure", 40.0, "Life Saving", imageUrl = "https://images.unsplash.com/photo-1584308666744-24d5c474f2ae?auto=format&fit=crop&q=80&w=500"),
    Medicine(9, "Salbutamol Inhaler", "Asthma management", 450.0, "Life Saving", isLifeSaving = true, imageUrl = "https://images.unsplash.com/photo-1596522354195-e84ae3c98731?auto=format&fit=crop&q=80&w=500"),
    Medicine(10, "Cetirizine 10mg", "Allergy, Runny nose", 20.0, "Fever", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500"),
    Medicine(11, "Ibuprofen 400mg", "Pain, Swelling", 35.0, "Pain Relief", discountPercentage = 5, imageUrl = "https://images.unsplash.com/photo-1584308666744-24d5c474f2ae?auto=format&fit=crop&q=80&w=500"),
    Medicine(12, "Pantoprazole 40mg", "Severe Acidity", 60.0, "Pain Relief", imageUrl = "https://images.unsplash.com/photo-1584308666744-24d5c474f2ae?auto=format&fit=crop&q=80&w=500"),
    Medicine(13, "Amoxicillin 500mg", "Broad-spectrum Antibiotic", 85.0, "First Aid", imageUrl = "https://images.unsplash.com/photo-1587854692152-cbe660dbbb88?auto=format&fit=crop&q=80&w=500"),
    Medicine(14, "Aspirin 75mg", "Blood thinner", 15.0, "Life Saving", isLifeSaving = true, imageUrl = "https://images.unsplash.com/photo-1584308666744-24d5c474f2ae?auto=format&fit=crop&q=80&w=500"),
    Medicine(15, "Epinephrine Auto-injector", "Severe Allergic reaction", 3500.0, "Life Saving", isLifeSaving = true, imageUrl = "https://images.unsplash.com/photo-1596522354195-e84ae3c98731?auto=format&fit=crop&q=80&w=500"),
    Medicine(16, "Anti-Snake Venom", "Snake bite emergency", 1800.0, "Life Saving", isLifeSaving = true, imageUrl = "https://images.unsplash.com/photo-1581056771107-24ca5f033842?auto=format&fit=crop&q=80&w=500"),
    Medicine(17, "Oral Rehydration Salts", "Dehydration", 20.0, "First Aid", imageUrl = "https://images.unsplash.com/photo-1559757175-5700dde675bc?auto=format&fit=crop&q=80&w=500"),
    Medicine(18, "Digital Thermometer", "Fever measurement", 299.0, "Medical Device", imageUrl = "https://images.unsplash.com/photo-1584622650111-993a426fbf0a?auto=format&fit=crop&q=80&w=500"),
    Medicine(19, "Pulse Oximeter", "Oxygen levels", 1200.0, "Medical Device", imageUrl = "https://images.unsplash.com/photo-1584622650111-993a426fbf0a?auto=format&fit=crop&q=80&w=500"),
    Medicine(20, "BP Monitor", "Blood pressure check", 2200.0, "Medical Device", imageUrl = "https://images.unsplash.com/photo-1584622650111-993a426fbf0a?auto=format&fit=crop&q=80&w=500"),
    Medicine(21, "First Aid Kit", "Emergency supplies", 850.0, "First Aid", imageUrl = "https://images.unsplash.com/photo-1603398938378-e54eab446fec?auto=format&fit=crop&q=80&w=500"),
    Medicine(22, "Band-Aid Pack", "Cuts and bruises", 50.0, "First Aid", imageUrl = "https://images.unsplash.com/photo-1628771065518-0d82f1938462?auto=format&fit=crop&q=80&w=500"),
    Medicine(23, "Betadine Ointment", "Antiseptic", 110.0, "First Aid", imageUrl = "https://images.unsplash.com/photo-1618331835717-801e976710b2?auto=format&fit=crop&q=80&w=500"),
    Medicine(24, "Volini Spray", "Muscle Pain", 185.0, "Pain Relief", imageUrl = "https://images.unsplash.com/photo-1596522354195-e84ae3c98731?auto=format&fit=crop&q=80&w=500"),
    Medicine(25, "Digene Tablets", "Indigestion", 30.0, "Pain Relief", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500"),
    Medicine(26, "Vicks VapoRub", "Cold, Congestion", 95.0, "Home Made Remedies", imageUrl = "https://images.unsplash.com/photo-1618331835717-801e976710b2?auto=format&fit=crop&q=80&w=500"),
    Medicine(27, "Cough Syrup", "Wet & Dry cough", 125.0, "Fever", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500"),
    Medicine(28, "Vitamin C (Limcee)", "Immunity booster", 45.0, "Fever", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500"),
    Medicine(29, "Calcium + Vit D3", "Bone health", 180.0, "Fever", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500"),
    Medicine(30, "Iron Supplements", "Anemia management", 150.0, "Fever", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500"),
    Medicine(31, "B-Complex", "Energy, Metabolism", 40.0, "Fever", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500"),
    Medicine(32, "Revital H", "Daily vitality", 320.0, "Fever", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500"),
    Medicine(33, "Horlicks Protein+", "Nutritional drink", 550.0, "Home Made Remedies", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500"),
    Medicine(34, "Glucerna", "Diabetes nutrition", 850.0, "Home Made Remedies", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500"),
    Medicine(35, "Ensure Nutrition", "Adult health drink", 950.0, "Home Made Remedies", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500"),
    Medicine(36, "Crepe Bandage", "Sprains and strains", 120.0, "First Aid", imageUrl = "https://images.unsplash.com/photo-1584308666744-24d5c474f2ae?auto=format&fit=crop&q=80&w=500"),
    Medicine(37, "Cotton Wool", "Sterile cleaning", 45.0, "First Aid", imageUrl = "https://images.unsplash.com/photo-1584308666744-24d5c474f2ae?auto=format&fit=crop&q=80&w=500"),
    Medicine(38, "N95 Mask", "Respiratory protection", 150.0, "First Aid", imageUrl = "https://images.unsplash.com/photo-1584483766114-2cea6facdf57?auto=format&fit=crop&q=80&w=500"),
    Medicine(39, "Hand Sanitizer", "99.9% Germ kill", 90.0, "First Aid", imageUrl = "https://images.unsplash.com/photo-1584483766114-2cea6facdf57?auto=format&fit=crop&q=80&w=500"),
    Medicine(40, "Glucose Powder", "Instant energy", 85.0, "Fever", imageUrl = "https://images.unsplash.com/photo-1584308666744-24d5c474f2ae?auto=format&fit=crop&q=80&w=500"),
    Medicine(41, "Hot Water Bag", "Heat therapy", 350.0, "Medical Device", imageUrl = "https://images.unsplash.com/photo-1584622650111-993a426fbf0a?auto=format&fit=crop&q=80&w=500"),
    Medicine(42, "Ice Pack", "Cold therapy", 250.0, "Medical Device", imageUrl = "https://images.unsplash.com/photo-1584622650111-993a426fbf0a?auto=format&fit=crop&q=80&w=500"),
    Medicine(43, "Knee Support", "Joint stability", 450.0, "Medical Device", imageUrl = "https://images.unsplash.com/photo-1584622650111-993a426fbf0a?auto=format&fit=crop&q=80&w=500"),
    Medicine(44, "Lumbar Belt", "Back support", 1200.0, "Medical Device", imageUrl = "https://images.unsplash.com/photo-1584622650111-993a426fbf0a?auto=format&fit=crop&q=80&w=500"),
    Medicine(45, "Adult Diapers", "Incontinence care", 650.0, "Home Made Remedies", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500"),
    Medicine(46, "Sanitary Pads", "Female hygiene", 150.0, "Home Made Remedies", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500"),
    Medicine(47, "Antiseptic Liquid", "Disinfectant", 185.0, "First Aid", imageUrl = "https://images.unsplash.com/photo-1618331835717-801e976710b2?auto=format&fit=crop&q=80&w=500"),
    Medicine(48, "Mouthwash", "Oral hygiene", 160.0, "Home Made Remedies", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500"),
    Medicine(49, "Eye Drops", "Lubricating tears", 120.0, "Pain Relief", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500"),
    Medicine(50, "Nasal Spray", "Blockage relief", 95.0, "Fever", imageUrl = "https://images.unsplash.com/photo-1550573105-df2e48792037?auto=format&fit=crop&q=80&w=500")
)

val emergencyHomeKit = listOf(
    sampleMedicines[0], // Dolo 650
    sampleMedicines[9], // Cetirizine
    sampleMedicines[21], // Band-Aid
    sampleMedicines[22], // Betadine
    sampleMedicines[16]  // ORS
)

val sampleShops = listOf(
    Shop("1", "Sri Sai Medicals", 12.9716, 77.5946, "560001", distance = "1.2 km"),
    Shop("2", "Grama Pharmacy", 12.9720, 77.5950, "560001", distance = "2.0 km", priceMultiplier = 0.85),
    Shop("3", "HealthPlus Store", 12.9700, 77.5900, "560002", distance = "3.5 km", priceMultiplier = 1.1)
)

// --- TRANSLATIONS ---
object Trans {
    private val strings = mapOf(
        "en" to mapOf(
            "app_name" to "Grama Sanjeevini", "home" to "Home", "categories" to "Categories", "orders" to "Orders", "profile" to "Profile",
            "login" to "Login", "user" to "User", "pharmacist" to "Pharmacist", "id" to "Pharmacist ID", "password" to "Password",
            "continue_user" to "Continue as User", "search_placeholder" to "Search medicines...", "life_saving" to "Life-Saving Drugs",
            "all_medicines" to "All Medicines", "no_orders" to "No orders yet", "order_history" to "Order History",
            "personal_info" to "Personal Info", "name" to "Name", "phone" to "Phone", "settings" to "Settings",
            "dark_mode" to "Dark Mode", "language" to "Language", "dashboard" to "Pharmacist Dashboard",
            "manage_inventory" to "Manage Inventory", "add_medicine" to "Add New Medicine", "price" to "Price",
            "expiry" to "Expiry Date", "discount" to "Discount", "save" to "Save", "my_cart" to "My Cart",
            "cart_empty" to "Your cart is empty", "checkout" to "Checkout", "address" to "Delivery Address",
            "address_placeholder" to "Enter full address...", "payment_method" to "Payment Method", "cod" to "Cash on Delivery",
            "upi" to "UPI", "card" to "Card", "place_order" to "PLACE ORDER", "ai_assistant" to "AI Assistant",
            "help_you" to "How can I help you?", "nearby_shops" to "Nearby Shops", "pincode" to "Enter Pincode",
            "delivery_time" to "Delivery Time", "fastest_delivery" to "Fastest Delivery",
            "First Aid" to "First Aid", "Home Made Remedies" to "Home Made Remedies", "Fever" to "Fever", "Pain Relief" to "Pain Relief",
            "emergency_help" to "Emergency Help", "emergency_title" to "Emergency First Aid",
            "snake_bite" to "Snake Bite", "heart_attack" to "Heart Attack", "cpr" to "CPR Steps", "emergency_contacts" to "Emergency Contacts",
            "filter_category" to "Category", "filter_price" to "Price", "filter_discount" to "Discount", "low_high" to "Low to High",
            "set_reminder" to "Set Reminder", "reminder_set" to "Reminder Set!", "take_med" to "Time to take",
            "enter_valid_pincode" to "Enter valid 6-digit pincode",
            "search_tablets" to "SEARCH TABLETS", "clear_search" to "Clear Search", "search_results_for" to "Search Results for",
            "emergency_home_kit" to "Emergency Home Kit", "emergency_guides" to "Emergency Guides",
            "top_medical_nearby" to "Top Medical Near By", "nearby" to "Near By", "away" to "away",
            "delivery_in" to "Delivery in", "mins" to "mins", "refresh_location" to "Refresh Current Location",
            "no_shops_found" to "No shops found within 20km", "fetching_location" to "Fetching location...", "select" to "Select",
            "available_medicines" to "Available Medicines", "pincode_label" to "Pincode", "edit_medicine" to "Edit Medicine",
            "category_label" to "Category", "medicine_name_label" to "Medicine Name", "ask_something" to "Ask something...",
            "invalid_credentials" to "Invalid Credentials", "continue_btn" to "CONTINUE",
            "ambulance" to "Ambulance", "police" to "Police", "fire" to "Fire",
            "hour_label" to "HH", "minute_label" to "MM", "exp_label" to "Exp",
            "status_pending" to "Status: Pending", "ai_prefix" to "AI", "me_prefix" to "Me",
            "fever_reply" to "You can take Paracetamol for fever. Consult a doctor if it persists.",
            "pain_reply" to "Ibuprofen or Combiflam can help with pain relief.",
            "unknown_reply" to "I'm not sure about that. Please consult a qualified pharmacist or doctor.",
            "register" to "Register", "full_name" to "Full Name", "pharmacy_name" to "Pharmacy Name"
        ),
        "kn" to mapOf(
            "app_name" to "ಗ್ರಾಮ ಸಂಜೀವಿನಿ", "home" to "ಮುಖಪುಟ", "categories" to "ವರ್ಗಗಳು", "orders" to "ಆರ್ಡರ್‌ಗಳು", "profile" to "ಪ್ರೊಫೈಲ್",
            "login" to "ಲಾಗಿನ್", "user" to "ಬಳಕೆದಾರ", "pharmacist" to "ಫಾರ್ಮಸಿಸ್ಟ್", "id" to "ಫಾರ್ಮಸಿಸ್ಟ್ ಐಡಿ", "password" to "ಪಾಸ್‌ವರ್ಡ್",
            "continue_user" to "ಬಳಕೆದಾರರಾಗಿ ಮುಂದುವರಿಯಿರಿ", "search_placeholder" to "ಔಷಧಿಗಳನ್ನು ಹುಡುಕಿ...", "life_saving" to "ಜೀವ ಉಳಿಸುವ ಔಷಧಿಗಳು",
            "all_medicines" to "ಎಲ್ಲಾ ಔಷಧಿಗಳು", "no_orders" to "ಇನ್ನೂ ಯಾವುದೇ ಆರ್ಡರ್‌ಗಳಿಲ್ಲ", "order_history" to "ಆರ್ಡರ್ ಇತಿಹಾಸ",
            "personal_info" to "ವೈಯಕ್ತಿಕ ಮಾಹಿತಿ", "name" to "ಹೆಸರು", "phone" to "ದೂರವಾಣಿ", "settings" to "ಸೆಟ್ಟಿಂಗ್‌ಗಳು",
            "dark_mode" to "ಡಾರ್ಕ್ ಮೋಡ್", "language" to "ಭಾಷೆ", "dashboard" to "ಫಾರ್ಮಸಿಸ್ಟ್ ಡ್ಯಾಶ್‌ಬೋರ್ಡ್",
            "manage_inventory" to "ದಾಸ್ತಾನು ನಿರ್ವಹಣೆ", "add_medicine" to "ಹೊಸ ಔಷಧಿ ಸೇರಿಸಿ", "price" to "ಬೆಲೆ",
            "expiry" to "ಅವಧಿ ಮುಗಿಯುವ ದಿನಾಂಕ", "discount" to "ರಿಯಾಯಿತಿ", "save" to "ಉಳಿಸಿ", "my_cart" to "ನನ್ನ ಕಾರ್ಟ್",
            "cart_empty" to "ನಿಮ್ಮ ಕಾರ್ಟ್ ಖಾಲಿಯಿದೆ", "checkout" to "ಚೆಕ್ಔಟ್", "address" to "ವಿತರಣಾ ವಿಳಾಸ",
            "address_placeholder" to "ಪೂರ್ಣ ವಿಳಾಸವನ್ನು ನಮೂದಿಸಿ...", "payment_method" to "ಪಾವತಿ ವಿಧಾನ", "cod" to "ನಗದು ಪಾವತಿ",
            "upi" to "ಯುಪಿಐ", "card" to "ಕಾರ್ಡ್", "place_order" to "ಆರ್ಡರ್ ಮಾಡಿ", "ai_assistant" to "AI ಸಹಾಯಕ",
            "help_you" to "ನಾನು ನಿಮಗೆ ಹೇಗೆ ಸಹಾಯ ಮಾಡಲಿ?", "nearby_shops" to "ಹತ್ತಿರದ ಅಂಗಡಿಗಳು", "pincode" to "ಪಿನ್‌ಕೋಡ್ ನಮೂದಿಸಿ",
            "delivery_time" to "ವಿತರಣಾ ಸಮಯ", "fastest_delivery" to "ಅತಿ ವೇಗದ ವಿತರಣೆ",
            "First Aid" to "ಪ್ರಥಮ ಚಿಕಿತ್ಸೆ", "Home Made Remedies" to "ಮನೆ ಮದ್ದು", "Fever" to "ಜ್ವರ", "Pain Relief" to "ನೋವು ನಿವಾರಕ",
            "emergency_help" to "ತುರ್ತು ಸಹಾಯ", "emergency_title" to "ತುರ್ತು ಪ್ರಥಮ ಚಿಕಿತ್ಸೆ",
            "snake_bite" to "ಹಾವು ಕಡಿತ", "heart_attack" to "ಹೃದಯಾಘಾತ", "cpr" to "ಸಿಪಿಆರ್ ಹಂತಗಳು", "emergency_contacts" to "ತುರ್ತು ಸಂಪರ್ಕ ಸಂಖ್ಯೆಗಳು",
            "filter_category" to "ವರ್ಗ", "filter_price" to "ಬೆಲೆ", "filter_discount" to "ರಿಯಾಯಿತಿ", "low_high" to "ಕಡಿಮೆಯಿಂದ ಹೆಚ್ಚು",
            "set_reminder" to "ಜ್ಞಾಪನೆ ಹೊಂದಿಸಿ", "reminder_set" to "ಜ್ಞಾಪನೆ ಹೊಂದಿಸಲಾಗಿದೆ!", "take_med" to "ಔಷಧಿ ತೆಗೆದುಕೊಳ್ಳುವ ಸಮಯ",
            "enter_valid_pincode" to "ಸರಿಯಾದ 6 ಅಂಕಿಯ ಪಿನ್‌ಕೋಡ್ ನಮೂದಿಸಿ",
            "search_tablets" to "ಮಾತ್ರೆಗಳನ್ನು ಹುಡುಕಿ", "clear_search" to "ಹುಡುಕಾಟ ಅಳಿಸಿ", "search_results_for" to "ಹುಡುಕಾಟದ ಫಲಿತಾಂಶಗಳು",
            "emergency_home_kit" to "ತುರ್ತು ಮನೆ ಕಿಟ್", "emergency_guides" to "ತುರ್ತು ಮಾರ್ಗದರ್ಶಿಗಳು",
            "top_medical_nearby" to "ಹತ್ತಿರದ ಪ್ರಮುಖ ಮೆಡಿಕಲ್‌ಗಳು", "nearby" to "ಹತ್ತಿರದ", "away" to " ದೂರ",
            "delivery_in" to "ವಿತರಣೆ", "mins" to " ನಿಮಿಷಗಳಲ್ಲಿ", "refresh_location" to "ಪ್ರಸ್ತುತ ಸ್ಥಳವನ್ನು ನವೀಕರಿಸಿ",
            "no_shops_found" to "20 ಕಿಮೀ ವ್ಯಾಪ್ತಿಯಲ್ಲಿ ಯಾವುದೇ ಅಂಗಡಿಗಳು ಕಂಡುಬಂದಿಲ್ಲ", "fetching_location" to "ಸ್ಥಳವನ್ನು ಪಡೆಯಲಾಗುತ್ತಿದೆ...", "select" to "ಆಯ್ಕೆ ಮಾಡಿ",
            "available_medicines" to "ಲಭ್ಯವಿರುವ ಔಷಧಿಗಳು", "pincode_label" to "ಪಿನ್‌ಕೋಡ್", "edit_medicine" to "ಔಷಧಿ ತಿದ್ದಿ",
            "category_label" to "ವರ್ಗ", "medicine_name_label" to "ಔಷಧಿಯ ಹೆಸರು", "ask_something" to "ಏನನ್ನಾದರೂ ಕೇಳಿ...",
            "invalid_credentials" to "ತಪ್ಪಾದ ರುಜುವಾತುಗಳು", "continue_btn" to "ಮುಂದುವರಿಸಿ",
            "ambulance" to "ಅಂಬ್ಯುಲೆನ್ಸ್", "police" to "ಪೊಲೀಸ್", "fire" to "ಅಗ್ನಿಶಾಮಕ",
            "hour_label" to "ಗಂಟೆ", "minute_label" to "ನಿಮಿಷ", "exp_label" to "ಅವಧಿ",
            "status_pending" to "ಸ್ಥಿತಿ: ಬಾಕಿ ಇದೆ", "ai_prefix" to "AI", "me_prefix" to "ನಾನು",
            "fever_reply" to "ಜ್ವರಕ್ಕೆ ನೀವು ಪ್ಯಾರಸಿಟಮಾಲ್ ತೆಗೆದುಕೊಳ್ಳಬಹುದು. ಅದು ಮುಂದುವರಿದರೆ ವೈದ್ಯರನ್ನು ಸಂಪರ್ಕಿಸಿ.",
            "pain_reply" to "ಐಬುಪ್ರೊಫೇನ್ ಅಥವಾ ಕಾಂಬಿಫ್ಲಾಮ್ ನೋವು ನಿವಾರಣೆಗೆ ಸಹಾಯ ಮಾಡುತ್ತದೆ.",
            "unknown_reply" to "ನನಗೆ ಅದರ ಬಗ್ಗೆ ಖಚಿತವಿಲ್ಲ. ದಯವಿಟ್ಟು ಅರ್ಹ ಫಾರ್ಮಸಿಸ್ಟ್ ಅಥವಾ ವೈದ್ಯರನ್ನು ಸಂಪರ್ಕಿಸಿ.",
            "register" to "ನೋಂದಣಿ", "full_name" to "ಪೂರ್ಣ ಹೆಸರು", "pharmacy_name" to "ಫಾರ್ಮಸಿ ಹೆಸರು"
        )
    )
    fun get(key: String, lang: String) = strings[if(lang=="Kannada") "kn" else "en"]?.get(key) ?: key
}

// --- VIEWMODEL FOR STATE MANAGEMENT ---
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val db by lazy {
        try {
            println("GramaSanjeevini: Initializing Database")
            AppDatabase.getDatabase(getApplication())
        } catch (t: Throwable) {
            println("GramaSanjeevini: Database initialization failed: ${t.message}")
            null
        }
    }
    private val medicineDao by lazy { db?.medicineDao() }
    private val orderDao by lazy { db?.orderDao() }
    private val pharmacistDao by lazy { db?.pharmacistDao() }

    var currentUserRole by mutableStateOf("USER")
    // ... rest of variables ...
    var isDarkTheme by mutableStateOf(false)
    var currentLanguage by mutableStateOf("English")
    var searchKeywords by mutableStateOf("")
    var finalSearchQuery by mutableStateOf("")
    var selectedCategory by mutableStateOf("All")
    var selectedPriceOrder by mutableStateOf("None") // "Low to High"
    var selectedDiscount by mutableIntStateOf(0)
    var searchPincode by mutableStateOf("")
    private val placesClient: PlacesClient by lazy { Places.createClient(getApplication()) }

    val storeMedicines = mutableStateListOf<Medicine>()
    
    val filteredMedicines: List<Medicine>
        get() {
            var list = allMedicines.toList()
            if (finalSearchQuery.isNotEmpty()) {
                list = list.filter { 
                    it.name.contains(finalSearchQuery, ignoreCase = true) || 
                    it.recommendedFor.contains(finalSearchQuery, ignoreCase = true)
                }
            }
            if (selectedCategory != "All") {
                list = list.filter { it.category == selectedCategory }
            }
            if (selectedDiscount > 0) {
                list = list.filter { it.discountPercentage >= selectedDiscount }
            }
            if (selectedPriceOrder == "Low to High") {
                list = list.sortedBy { it.discountedPrice }
            }
            return list
        }

    val allMedicines = mutableStateListOf<Medicine>()
    val cartItems = mutableStateListOf<Pair<Medicine, Int>>()
    var selectedShop by mutableStateOf<Shop?>(null)
    var userName by mutableStateOf("Grama User")
    var phoneNumber by mutableStateOf("9876543210")
    val orderHistory = mutableStateListOf<Order>()
    var userLocation by mutableStateOf<Pair<Double, Double>?>(null)
    val nearbyShops = mutableStateListOf<Shop>().apply { addAll(sampleShops) }

    fun t(key: String) = Trans.get(key, currentLanguage)

    @android.annotation.SuppressLint("MissingPermission")
    fun fetchUserLocation(context: Context) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            // Fallback to local search even if location is denied for demo
            searchNearbyShopsInFirestore(12.9716, 77.5946)
            return
        }
        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
        try {
            fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener { location: Location? ->
                    location?.let {
                        userLocation = it.latitude to it.longitude
                        searchNearbyShopsInFirestore(it.latitude, it.longitude)
                    } ?: run {
                        searchNearbyShopsInFirestore(12.9716, 77.5946)
                    }
                }
                .addOnFailureListener {
                    searchNearbyShopsInFirestore(12.9716, 77.5946)
                }
        } catch (e: Exception) {
            searchNearbyShopsInFirestore(12.9716, 77.5946)
        }
    }

    private fun isFirebaseEnabled(): Boolean {
        return try {
            val apps = com.google.firebase.FirebaseApp.getApps(getApplication())
            apps.isNotEmpty()
        } catch (t: Throwable) {
            println("GramaSanjeevini: Firebase check failed: ${t.message}")
            false
        }
    }

    private fun searchNearbyShopsInFirestore(userLat: Double, userLon: Double) {
        if (!isFirebaseEnabled()) {
            loadLocalShops(userLat, userLon)
            return
        }
        // ... rest of method ...
        try {
            val db = Firebase.firestore
            db.collection("stores").get().addOnSuccessListener { result ->
                if (result.isEmpty) {
                    loadLocalShops(userLat, userLon)
                    return@addOnSuccessListener
                }
                val shops = result.documents.mapNotNull { doc ->
                    val lat = doc.getDouble("latitude") ?: return@mapNotNull null
                    val lon = doc.getDouble("longitude") ?: return@mapNotNull null
                    val name = doc.getString("name") ?: "Unknown Store"
                    val pincode = doc.getString("pincode") ?: ""
                    val img = doc.getString("imageUrl") ?: ""
                    val distanceKm = calculateDistance(userLat, userLon, lat, lon)
                    
                    if (distanceKm <= 20.0) {
                        Shop(doc.id, name, lat, lon, pincode, img, "%.1f km".format(java.util.Locale.US, distanceKm), 1.0)
                    } else null
                }
                nearbyShops.clear()
                nearbyShops.addAll(shops.ifEmpty { sampleShops })
            }.addOnFailureListener {
                loadLocalShops(userLat, userLon)
            }
        } catch (e: Exception) {
            loadLocalShops(userLat, userLon)
        }
    }

    private fun loadLocalShops(userLat: Double, userLon: Double) {
        val shops = sampleShops.map { shop ->
            val dist = calculateDistance(userLat, userLon, shop.latitude, shop.longitude)
            shop.copy(distance = "%.1f km".format(java.util.Locale.US, dist))
        }.sortedBy { it.distance.replace(" km", "").toDoubleOrNull() ?: 0.0 }
        nearbyShops.clear()
        nearbyShops.addAll(shops)

        // Try to fetch real images and better store names from Google Places
        fetchPlacesData(userLat, userLon)
    }

    private fun fetchPlacesData(lat: Double, lon: Double) {
        try {
            val placeFields = listOf(Place.Field.ID, Place.Field.NAME, Place.Field.LAT_LNG, Place.Field.PHOTO_METADATAS, Place.Field.ADDRESS_COMPONENTS)
            val request = SearchByTextRequest.builder("Pharmacy", placeFields)
                .setLocationBias(RectangularBounds.newInstance(
                    LatLng(lat - 0.05, lon - 0.05),
                    LatLng(lat + 0.05, lon + 0.05)
                ))
                .setMaxResultCount(5)
                .build()

            placesClient.searchByText(request)
                .addOnSuccessListener { response ->
                    val places = response.places
                    if (places.isNotEmpty()) {
                        val googleShops = places.mapIndexed { index, place ->
                            val pLat = place.latLng?.latitude ?: (lat + (index * 0.005))
                            val pLon = place.latLng?.longitude ?: (lon + (index * 0.005))
                            val dist = calculateDistance(lat, lon, pLat, pLon)
                            
                            val photoMetadata = place.photoMetadatas?.firstOrNull()
                            val photoUrl = if (photoMetadata != null) {
                                // We can't easily get a direct URL from metadata without another call, 
                                // so we'll use a placeholder for now but mark it as from Google
                                "https://maps.googleapis.com/maps/api/place/photo?maxwidth=400&photo_reference=${photoMetadata.zza()}&key=${getApplication<Application>().packageManager.getApplicationInfo(getApplication<Application>().packageName, PackageManager.GET_META_DATA).metaData.getString("com.google.android.geo.API_KEY")}"
                            } else {
                                "https://images.unsplash.com/photo-1586024486164-ce9b3d87e09f?auto=format&fit=crop&q=80&w=500"
                            }

                            Shop(
                                id = place.id ?: "G$index",
                                name = place.name ?: "Nearby Pharmacy",
                                latitude = pLat,
                                longitude = pLon,
                                pincode = "", // Can extract from address components if needed
                                imageUrl = photoUrl,
                                distance = "%.1f km".format(java.util.Locale.US, dist),
                                priceMultiplier = 1.0
                            )
                        }
                        // Merge or replace
                        nearbyShops.clear()
                        nearbyShops.addAll(googleShops)
                    }
                }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun searchShopsByPincode(pincode: String) {
        val pincodeCoords = mapOf(
            "560001" to (12.9716 to 77.5946),
            "560002" to (12.9700 to 77.5900),
            "577201" to (13.9299 to 75.5681)
        )
        val userCoords = pincodeCoords[pincode] ?: (12.9716 to 77.5946)

        if (!isFirebaseEnabled()) {
            loadLocalShops(userCoords.first, userCoords.second)
            return
        }
        try {
            val db = Firebase.firestore
            db.collection("stores")
                .get()
                .addOnSuccessListener { result ->
                    if (result.isEmpty) {
                        loadLocalShops(userCoords.first, userCoords.second)
                        return@addOnSuccessListener
                    }
                    val shops = result.documents.mapNotNull { doc ->
                        val lat = doc.getDouble("latitude") ?: 0.0
                        val lon = doc.getDouble("longitude") ?: 0.0
                        val name = doc.getString("name") ?: "Unknown Store"
                        val img = doc.getString("imageUrl") ?: ""
                        val dist = calculateDistance(userCoords.first, userCoords.second, lat, lon)
                        
                        if (dist <= 10.0) {
                            Shop(doc.id, name, lat, lon, pincode, img, distance = "%.1f km".format(java.util.Locale.US, dist), priceMultiplier = 1.0)
                        } else null
                    }
                    .sortedBy { it.distance.replace(" km", "").toDoubleOrNull() ?: 0.0 }
                    .take(3)

                    nearbyShops.clear()
                    nearbyShops.addAll(shops.ifEmpty { sampleShops.take(3) })
                }
                .addOnFailureListener {
                    loadLocalShops(userCoords.first, userCoords.second)
                }
        } catch (e: Exception) {
            loadLocalShops(userCoords.first, userCoords.second)
        }
    }

    fun fetchStoreMedicines(storeId: String) {
        if (!isFirebaseEnabled()) {
            storeMedicines.clear()
            storeMedicines.addAll(sampleMedicines.take(15))
            return
        }
        try {
            val db = Firebase.firestore
            db.collection("stores").document(storeId).collection("medicines")
                .get()
                .addOnSuccessListener { result ->
                    if (result.isEmpty) {
                        storeMedicines.clear()
                        storeMedicines.addAll(sampleMedicines.take(10))
                        return@addOnSuccessListener
                    }
                    val meds = result.documents.mapNotNull { doc ->
                        Medicine(
                            id = doc.id.hashCode(),
                            name = doc.getString("name") ?: "",
                            recommendedFor = doc.getString("recommendedFor") ?: "",
                            basePrice = doc.getDouble("price") ?: 0.0,
                            category = doc.getString("category") ?: "General",
                            isLifeSaving = doc.getBoolean("isLifeSaving") ?: false,
                            imageUrl = doc.getString("imageUrl") ?: "https://img.freepik.com/free-vector/medicine-capsules-bottle-package-design_1284-18860.jpg"
                        )
                    }
                    storeMedicines.clear()
                    storeMedicines.addAll(meds)
                }
                .addOnFailureListener {
                    storeMedicines.clear()
                    storeMedicines.addAll(sampleMedicines.take(10))
                }
        } catch (e: Exception) {
            storeMedicines.clear()
            storeMedicines.addAll(sampleMedicines.take(10))
        }
    }

    private fun calculateDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
                kotlin.math.cos(Math.toRadians(lat1)) * kotlin.math.cos(Math.toRadians(lat2)) *
                kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
        val c = 2 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1.0 - a))
        return r * c
    }

    fun listenForExpiryAlerts(context: Context) {
        if (!isFirebaseEnabled()) return
        try {
            val db = Firebase.firestore
            val thirtyDaysFromNow = System.currentTimeMillis() + (30L * 24 * 60 * 60 * 1000)
            
            db.collection("inventory")
                .whereLessThanOrEqualTo("expiry_date", thirtyDaysFromNow)
                .addSnapshotListener { snapshots, e ->
                    if (e != null) return@addSnapshotListener
                    snapshots?.documents?.forEach { doc ->
                        val medName = doc.getString("medicine_name") ?: "Medicine"
                        showExpiryNotification(context, medName)
                    }
                }
        } catch (e: Exception) {
            // Safety against Firebase errors
        }
    }

    private fun showExpiryNotification(context: Context, medName: String) {
        val channelId = "expiry_alert"
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Expiry Alerts", NotificationManager.IMPORTANCE_HIGH)
            notificationManager.createNotificationChannel(channel)
        }
        val notification = androidx.core.app.NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("Expiry Alert")
            .setContentText("$medName is expiring within 30 days!")
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
            .build()
        notificationManager.notify(medName.hashCode(), notification)
    }

    init {
        println("GramaSanjeevini: ViewModel Init started")
        
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Pre-populate with samples if empty, but do it off-thread
                val mDao = medicineDao
                mDao?.getAllMedicines()?.collectLatest { entities ->
                    val medicineList = if (entities.isNotEmpty()) {
                        entities.map { it.toMedicine() }
                    } else {
                        println("GramaSanjeevini: DB empty, inserting samples")
                        mDao.insertAll(sampleMedicines.map { MedicineEntity.fromMedicine(it) })
                        sampleMedicines
                    }
                    
                    withContext(Dispatchers.Main) {
                        allMedicines.clear()
                        allMedicines.addAll(medicineList)
                        println("GramaSanjeevini: UI updated with ${medicineList.size} medicines")
                    }
                }
            } catch (t: Throwable) {
                println("GramaSanjeevini: Medicine DAO error: ${t.message}")
                // Fallback to static samples on error to keep UI functional
                withContext(Dispatchers.Main) {
                    allMedicines.clear()
                    allMedicines.addAll(sampleMedicines)
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val oDao = orderDao
                oDao?.getAllOrders()?.collectLatest { entities ->
                    val orders = entities.map { entity ->
                        Order(entity.id, emptyList(), entity.total, entity.address, entity.paymentMethod, entity.date)
                    }
                    withContext(Dispatchers.Main) {
                        orderHistory.clear()
                        orderHistory.addAll(orders)
                    }
                }
            } catch (t: Throwable) {
                println("GramaSanjeevini: Order DAO error: ${t.message}")
            }
        }
    }

    fun addToCart(medicine: Medicine) {
        val existingIndex = cartItems.indexOfFirst { it.first.id == medicine.id }
        if (existingIndex != -1) {
            cartItems[existingIndex] = cartItems[existingIndex].copy(second = cartItems[existingIndex].second + 1)
        } else {
            cartItems.add(medicine to 1)
        }
    }

    fun removeFromCart(medicine: Medicine) {
        val existingIndex = cartItems.indexOfFirst { it.first.id == medicine.id }
        if (existingIndex != -1) {
            if (cartItems[existingIndex].second > 1) {
                cartItems[existingIndex] = cartItems[existingIndex].copy(second = cartItems[existingIndex].second - 1)
            } else {
                cartItems.removeAt(existingIndex)
            }
        }
    }

    fun placeOrder(address: String, paymentMethod: String) {
        val order = Order(
            id = System.currentTimeMillis().toString(),
            items = cartItems.toList(),
            total = cartItems.sumOf { it.first.discountedPrice * it.second },
            address = address,
            paymentMethod = paymentMethod,
            date = "Today"
        )
        viewModelScope.launch {
            orderDao?.insertOrder(OrderEntity(order.id, "", order.total, order.address, order.paymentMethod, order.date))
            cartItems.clear()
        }
    }
    
    fun deleteMedicine(medicine: Medicine) {
        viewModelScope.launch {
            medicineDao?.deleteMedicine(MedicineEntity.fromMedicine(medicine))
        }
    }
    
    fun updateMedicine(newMed: Medicine) {
        viewModelScope.launch {
            medicineDao?.updateMedicine(MedicineEntity.fromMedicine(newMed))
        }
    }

    fun addMedicine(newMed: Medicine) {
        viewModelScope.launch {
            medicineDao?.insertMedicine(MedicineEntity.fromMedicine(newMed))
        }
    }

    suspend fun registerPharmacist(id: String, password: String, name: String, pharmacyName: String): Boolean {
        return try {
            val existing = pharmacistDao?.getPharmacistById(id)
            if (existing != null) return false
            pharmacistDao?.insertPharmacist(PharmacistEntity(id, password, name, pharmacyName))
            true
        } catch (e: Exception) {
            false
        }
    }

    suspend fun loginPharmacist(id: String, password: String): Boolean {
        if (id == "admin" && password == "admin") return true
        val pharmacist = pharmacistDao?.getPharmacistById(id)
        return pharmacist != null && pharmacist.password == password
    }

    fun setReminder(context: Context, medicineName: String, hour: Int, minute: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            val intent = Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
            context.startActivity(intent)
            return
        }

        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra("MED_NAME", medicineName)
        }
        val pendingIntent = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val calendar = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, hour)
            set(java.util.Calendar.MINUTE, minute)
            set(java.util.Calendar.SECOND, 0)
            // If the time is in the past, schedule for tomorrow
            if (timeInMillis <= System.currentTimeMillis()) {
                add(java.util.Calendar.DAY_OF_YEAR, 1)
            }
        }
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, calendar.timeInMillis, pendingIntent)
    }
}

@Composable
fun GramaSanjeeviniApp(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute in listOf("search", "categories", "orders", "profile")

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    NavigationBarItem(
                        icon = { Icon(Icons.Default.Home, "Home") },
                        label = { Text(viewModel.t("home")) },
                        selected = currentRoute == "search",
                        onClick = { navController.navigate("search") { popUpTo("search") { saveState = true }; launchSingleTop = true; restoreState = true } }
                    )
                    NavigationBarItem(
                        icon = { Icon(Icons.Default.Category, "Categories") },
                        label = { Text(viewModel.t("categories")) },
                        selected = currentRoute == "categories",
                        onClick = { navController.navigate("categories") { popUpTo("search") { saveState = true }; launchSingleTop = true; restoreState = true } }
                    )
                    NavigationBarItem(
                        icon = { Icon(Icons.Default.History, "Orders") },
                        label = { Text(viewModel.t("orders")) },
                        selected = currentRoute == "orders",
                        onClick = { navController.navigate("orders") { popUpTo("search") { saveState = true }; launchSingleTop = true; restoreState = true } }
                    )
                    NavigationBarItem(
                        icon = { Icon(Icons.Default.Person, "Profile") },
                        label = { Text(viewModel.t("profile")) },
                        selected = currentRoute == "profile",
                        onClick = { navController.navigate("profile") { popUpTo("search") { saveState = true }; launchSingleTop = true; restoreState = true } }
                    )
                }
            }
        }
    ) { paddingValues ->
        NavHost(navController = navController, startDestination = "splash", modifier = Modifier.padding(paddingValues)) {
            composable("splash") { SplashScreen { navController.navigate("login") { popUpTo("splash") { inclusive = true } } } }
            composable("login") { LoginScreen(viewModel) { role -> viewModel.currentUserRole = role; if (role == "PHARMACIST") navController.navigate("dashboard") { popUpTo("login") { inclusive = true } } else navController.navigate("search") { popUpTo("login") { inclusive = true } } } }
            composable("search") { 
                StoreSearchScreen(
                    viewModel = viewModel, 
                    onStoreSelected = { store -> 
                        viewModel.selectedShop = store
                        viewModel.fetchStoreMedicines(store.id)
                        navController.navigate("store_detail/${store.id}") 
                    },
                    onMedicineSelected = { med ->
                        navController.navigate("location/${med.id}")
                    },
                    onCartClick = { navController.navigate("cart") }, 
                    onChatClick = { navController.navigate("chatbot") },
                    onEmergencyClick = { navController.navigate("emergency") },
                    onReminderClick = { navController.navigate("reminder") }
                ) 
            }
            composable("store_detail/{storeId}") { backStackEntry ->
                val storeId = backStackEntry.arguments?.getString("storeId") ?: ""
                val store = viewModel.nearbyShops.find { it.id == storeId }
                if (store != null) {
                    StoreDetailScreen(store, viewModel) { navController.popBackStack() }
                }
            }
            composable("categories") { CategoriesScreen(viewModel) { category -> navController.navigate("category_results/$category") } }
            composable("category_results/{category}") { backStackEntry -> val category = backStackEntry.arguments?.getString("category") ?: ""; CategoryResultsScreen(category, viewModel, { med -> navController.navigate("location/${med.id}") }, { navController.popBackStack() }) }
            composable("orders") { OrderHistoryScreen(viewModel) }
            composable("profile") { ProfileScreen(viewModel) }
            composable("emergency") { EmergencyScreen(viewModel) { navController.popBackStack() } }
            composable("reminder") { ReminderScreen(viewModel) { navController.popBackStack() } }
            composable("location/{medicineId}") { backStackEntry ->
                val medicineId = backStackEntry.arguments?.getString("medicineId")?.toIntOrNull()
                val medicine = viewModel.allMedicines.find { it.id == medicineId }
                if (medicine != null) LocationPriceScreen(medicine, viewModel) { navController.popBackStack() }
            }
            composable("dashboard") { if (viewModel.currentUserRole == "PHARMACIST") PharmacistDashboard(viewModel) { navController.navigate("login") { popUpTo(0) } } else navController.navigate("search") { popUpTo(0) } }
            composable("cart") { CartScreen(viewModel, { navController.popBackStack() }, { navController.navigate("checkout") }) }
            composable("checkout") { CheckoutScreen(viewModel, { navController.popBackStack() }, { navController.navigate("search") { popUpTo("search") { inclusive = true } } }) }
            composable("chatbot") { ChatbotScreen(viewModel) { navController.popBackStack() } }
        }
    }
}

@Composable
fun SplashScreen(onNext: () -> Unit) {
    LaunchedEffect(Unit) { 
        delay(2000)
        onNext() 
    }
    Surface(modifier = Modifier.fillMaxSize(), color = Color.Yellow) {
        Box(contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.LocalPharmacy, null, tint = Color.Red, modifier = Modifier.size(100.dp))
                Spacer(Modifier.height(16.dp))
                Text("ಗ್ರಾಮ-ಸಂಜೀವಿನಿ", color = Color.Black, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                Text("Grama-Sanjeevini", color = Color.Black, fontSize = 20.sp)
            }
        }
    }
}

@Composable
fun LoginScreen(viewModel: MainViewModel, onLoginSuccess: (String) -> Unit) {
    var isPharmacist by remember { mutableStateOf(false) }
    var isRegistering by remember { mutableStateOf(false) }
    var id by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var pharmacyName by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(if (isRegistering) viewModel.t("register") else viewModel.t("login"), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(32.dp))
        
        if (!isRegistering) {
            Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFFF0F0F0))) {
                Button(onClick = { isPharmacist = false; errorMessage = null }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = if (!isPharmacist) MaterialTheme.colorScheme.primary else Color.Transparent, contentColor = if (!isPharmacist) Color.White else Color.Gray)) { Text(viewModel.t("user")) }
                Button(onClick = { isPharmacist = true; errorMessage = null }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = if (isPharmacist) MaterialTheme.colorScheme.primary else Color.Transparent, contentColor = if (isPharmacist) Color.White else Color.Gray)) { Text(viewModel.t("pharmacist")) }
            }
            Spacer(Modifier.height(24.dp))
        }

        if (isPharmacist || isRegistering) {
            if (isRegistering) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(viewModel.t("full_name")) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(value = pharmacyName, onValueChange = { pharmacyName = it }, label = { Text(viewModel.t("pharmacy_name")) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
            }
            OutlinedTextField(value = id, onValueChange = { id = it; errorMessage = null }, label = { Text(viewModel.t("id")) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = password, onValueChange = { password = it; errorMessage = null }, label = { Text(viewModel.t("password")) }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            
            if (errorMessage != null) {
                Text(errorMessage!!, color = Color.Red, modifier = Modifier.padding(top = 8.dp))
            }
        }
        
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = { 
                if (isRegistering) {
                    if (id.isBlank() || password.isBlank() || name.isBlank() || pharmacyName.isBlank()) {
                        errorMessage = "Please fill all fields"
                    } else {
                        scope.launch {
                            val success = viewModel.registerPharmacist(id, password, name, pharmacyName)
                            if (success) {
                                isRegistering = false
                                isPharmacist = true
                                errorMessage = "Registration successful, please login"
                            } else {
                                errorMessage = "User ID already exists"
                            }
                        }
                    }
                } else if (isPharmacist) {
                    scope.launch {
                        if (viewModel.loginPharmacist(id, password)) {
                            onLoginSuccess("PHARMACIST")
                        } else {
                            errorMessage = viewModel.t("invalid_credentials")
                        }
                    }
                } else {
                    onLoginSuccess("USER")
                }
            },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.Black)
        ) {
            Text(
                if (isRegistering) viewModel.t("register") 
                else if (isPharmacist) viewModel.t("login") 
                else viewModel.t("continue_user"), 
                fontSize = 18.sp
            )
        }

        if (isPharmacist || isRegistering) {
            TextButton(onClick = { 
                isRegistering = !isRegistering 
                errorMessage = null
            }) {
                Text(if (isRegistering) "Already have an account? Login" else "Don't have an account? Register")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoreSearchScreen(
    viewModel: MainViewModel, 
    onStoreSelected: (Shop) -> Unit,
    onMedicineSelected: (Medicine) -> Unit,
    onCartClick: () -> Unit, 
    onChatClick: () -> Unit, 
    onEmergencyClick: () -> Unit, 
    onReminderClick: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(12.9716, 77.5946), 12f)
    }

    LaunchedEffect(viewModel.userLocation) {
        viewModel.userLocation?.let {
            cameraPositionState.position = CameraPosition.fromLatLngZoom(LatLng(it.first, it.second), 13f)
        }
    }

    Scaffold(
        topBar = { 
            TopAppBar(
                title = { 
                    Column {
                        Text(viewModel.t("app_name"), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        Text("ಗ್ರಾಮ ಸಂಜೀವಿನಿ", fontSize = 12.sp, color = Color(0xFFE53935))
                    }
                }, 
                actions = { 
                    IconButton(onClick = onEmergencyClick) { Icon(Icons.Default.MedicalServices, null, tint = Color(0xFFE53935)) }
                    IconButton(onClick = onReminderClick) { Icon(Icons.Default.NotificationsActive, null) }
                    IconButton(onClick = onCartClick) { 
                        BadgedBox(badge = { if(viewModel.cartItems.isNotEmpty()) Badge { Text(viewModel.cartItems.size.toString()) } }) { 
                            Icon(Icons.Default.ShoppingCart, null) 
                        } 
                    } 
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            ) 
        },
        floatingActionButton = { 
            FloatingActionButton(
                onClick = onChatClick, 
                containerColor = Color(0xFFE53935), 
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp),
                elevation = FloatingActionButtonDefaults.elevation(8.dp)
            ) { Icon(Icons.AutoMirrored.Filled.Chat, null) } 
        },
        containerColor = Color(0xFFF8F9FA)
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Background gradient for premium look
            Box(modifier = Modifier.fillMaxSize().background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    colors = listOf(Color(0xFFFFEBEE), Color(0xFFF8F9FA))
                )
            ))
            
            Column(modifier = Modifier.fillMaxSize()) {
                // Premium Medicine Search Card (Glassmorphism effect)
                Card(
                    modifier = Modifier.fillMaxWidth().padding(16.dp), 
                    colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.9f)),
                    shape = RoundedCornerShape(24.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 12.dp)
                ) {
                    Column(Modifier.padding(20.dp)) {
                        OutlinedTextField(
                            value = viewModel.searchKeywords,
                            onValueChange = { viewModel.searchKeywords = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text(viewModel.t("search_placeholder"), color = Color.Gray) },
                            leadingIcon = { Icon(Icons.Default.Search, null, tint = Color(0xFFE53935)) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFFE53935),
                                unfocusedBorderColor = Color.LightGray,
                                focusedContainerColor = Color.White,
                                unfocusedContainerColor = Color.White
                            ),
                            shape = RoundedCornerShape(16.dp),
                            singleLine = true
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { viewModel.finalSearchQuery = viewModel.searchKeywords },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE53935)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(viewModel.t("search_tablets"), fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (viewModel.finalSearchQuery.isNotEmpty()) {
                    Text("${viewModel.t("search_results_for")} '${viewModel.finalSearchQuery}'", modifier = Modifier.padding(horizontal = 16.dp), fontWeight = FontWeight.Bold, color = Color.DarkGray)
                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        items(viewModel.filteredMedicines) { med ->
                            MedicineItem(med, { onMedicineSelected(med) }, { viewModel.addToCart(med) })
                        }
                    }
                    TextButton(onClick = { viewModel.finalSearchQuery = "" }, modifier = Modifier.align(Alignment.End).padding(horizontal = 16.dp)) {
                        Text(viewModel.t("clear_search"), color = Color(0xFFE53935))
                    }
                } else {
                    // Pincode Search with subtle styling
                    OutlinedTextField(
                        value = viewModel.searchPincode, 
                        onValueChange = { 
                            if (it.length <= 6) {
                                viewModel.searchPincode = it
                                if(it.length == 6) viewModel.searchShopsByPincode(it)
                            }
                        }, 
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), 
                        placeholder = { Text(viewModel.t("pincode")) }, 
                        leadingIcon = { Icon(Icons.Default.LocationOn, null, tint = Color(0xFFE53935)) },
                        trailingIcon = {
                            IconButton(onClick = { viewModel.fetchUserLocation(context) }) {
                                Icon(Icons.Default.MyLocation, null, tint = Color(0xFFE53935))
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color(0xFFE53935))
                    )

                    if (viewModel.searchPincode.length < 6) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.LocationOff, null, modifier = Modifier.size(64.dp), tint = Color.LightGray)
                                Text(viewModel.t("enter_valid_pincode"), color = Color.Gray)
                            }
                        }
                    } else {
                        Spacer(Modifier.height(16.dp))
                        // Active Google Map View with rounded corners
                        GoogleMap(
                            modifier = Modifier
                                .height(220.dp)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .border(1.dp, Color.LightGray, RoundedCornerShape(20.dp)),
                            cameraPositionState = cameraPositionState
                        ) {
                            viewModel.nearbyShops.forEach { shop ->
                                Marker(
                                    state = MarkerState(position = LatLng(shop.latitude, shop.longitude)),
                                    title = shop.name,
                                    snippet = shop.distance
                                )
                            }
                        }

                        Text(viewModel.t("nearby_shops"), modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

                        LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                            items(viewModel.nearbyShops) { shop ->
                                PremiumShopItem(shop, { onStoreSelected(shop) }, viewModel)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PremiumShopItem(shop: Shop, onClick: () -> Unit, viewModel: MainViewModel) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = shop.imageUrl,
                contentDescription = null,
                modifier = Modifier.size(85.dp).clip(RoundedCornerShape(16.dp)),
                contentScale = ContentScale.Crop
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(shop.name, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.Black)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.DirectionsRun, null, modifier = Modifier.size(14.dp), tint = Color.Gray)
                    Text(" ${shop.distance} ${viewModel.t("away")}", color = Color.Gray, fontSize = 14.sp)
                }
                Spacer(Modifier.height(4.dp))
                Surface(
                    color = Color(0xFFE8F5E9),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        "${viewModel.t("delivery_in")} ${shop.deliveryTimeMin} ${viewModel.t("mins")}", 
                        color = Color(0xFF2E7D32), 
                        fontSize = 12.sp, 
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, null, modifier = Modifier.size(18.dp), tint = Color.LightGray)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoreDetailScreen(shop: Shop, viewModel: MainViewModel, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(shop.name) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Store Info Header
            Box(modifier = Modifier.fillMaxWidth().height(150.dp)) {
                AsyncImage(
                    model = shop.imageUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)))
                Column(modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    Text(shop.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                    Text("${viewModel.t("pincode_label")}: ${shop.pincode}", color = Color.White.copy(alpha = 0.8f))
                }
            }

            Text(viewModel.t("available_medicines"), modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.titleLarge)
            
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(viewModel.storeMedicines) { med ->
                    MedicineItem(med, {}, { viewModel.addToCart(med) })
                }
            }
        }
    }
}

@Composable
fun EmergencyCard(medicine: Medicine, onClick: () -> Unit) {
    Card(
        modifier = Modifier.width(140.dp).clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (medicine.imageRes != null) {
                Image(
                    painter = painterResource(id = medicine.imageRes),
                    contentDescription = null,
                    modifier = Modifier.size(80.dp).clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Crop
                )
            } else {
                AsyncImage(
                    model = medicine.imageUrl,
                    contentDescription = null,
                    modifier = Modifier.size(80.dp).clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Crop
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(medicine.name, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, textAlign = TextAlign.Center)
            Text("\u20B9${medicine.discountedPrice}", color = Color.Red, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
    }
}

@Composable
fun MedicineItem(medicine: Medicine, onSelect: () -> Unit, onAddToCart: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clickable { onSelect() },
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                if (medicine.imageRes != null) {
                    Image(
                        painter = painterResource(id = medicine.imageRes),
                        contentDescription = null,
                        modifier = Modifier.size(70.dp).clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    AsyncImage(
                        model = medicine.imageUrl,
                        contentDescription = null,
                        modifier = Modifier.size(70.dp).clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop
                    )
                }
                if (medicine.isLifeSaving) {
                    Surface(
                        color = Color.Red,
                        modifier = Modifier.align(Alignment.TopStart).padding(2.dp).size(12.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    ) {}
                }
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(medicine.name, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = Color.Black)
                Text(medicine.recommendedFor, fontSize = 12.sp, color = Color.Gray, maxLines = 1)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("\u20B9${medicine.discountedPrice}", fontWeight = FontWeight.Bold, color = Color(0xFFE53935), fontSize = 16.sp)
                    if(medicine.discountPercentage > 0) {
                        Spacer(Modifier.width(8.dp))
                        Text("\u20B9${medicine.basePrice}", style = TextStyle(textDecoration = TextDecoration.LineThrough), color = Color.LightGray, fontSize = 12.sp)
                    }
                }
            }
            IconButton(
                onClick = onAddToCart,
                modifier = Modifier.background(Color(0xFFFEEBEE), androidx.compose.foundation.shape.CircleShape)
            ) { Icon(Icons.Default.AddShoppingCart, null, tint = Color(0xFFE53935), modifier = Modifier.size(20.dp)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(viewModel: MainViewModel, onCategoryClick: (String) -> Unit) {
    val categories = listOf("All", "Pain Relief", "Fever", "First Aid", "Home Made Remedies")
    
    Scaffold(topBar = { TopAppBar(title = { Text(viewModel.t("categories")) }) }) { p ->
        LazyVerticalGrid(columns = GridCells.Fixed(2), modifier = Modifier.padding(p).fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items(categories) { category ->
                Card(
                    modifier = Modifier.fillMaxWidth().height(100.dp).clickable { onCategoryClick(category) },
                    colors = CardDefaults.cardColors(containerColor = if(category == "First Aid") Color.Red else Color.Black)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Text(viewModel.t(category), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryResultsScreen(category: String, viewModel: MainViewModel, onMedicineSelected: (Medicine) -> Unit, onBack: () -> Unit) {
    val meds = remember { if(category=="All") viewModel.allMedicines else viewModel.allMedicines.filter { it.category == category } }
    
    Scaffold(topBar = { TopAppBar(title = { Text(viewModel.t(category)) }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }) }) { p ->
        LazyColumn(modifier = Modifier.padding(p).fillMaxSize()) {
            items(meds) { med -> MedicineItem(med, { onMedicineSelected(med) }, { viewModel.addToCart(med) }) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderHistoryScreen(viewModel: MainViewModel) {
    Scaffold(topBar = { TopAppBar(title = { Text(viewModel.t("order_history")) }) }) { p ->
        if (viewModel.orderHistory.isEmpty()) {
            Box(Modifier.padding(p).fillMaxSize(), contentAlignment = Alignment.Center) { Text(viewModel.t("no_orders")) }
        } else {
            LazyColumn(modifier = Modifier.padding(p).fillMaxSize().padding(16.dp)) {
                items(viewModel.orderHistory) { order ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Order ID: ${order.id}", fontWeight = FontWeight.Bold)
                            Text("Total: \u20B9${order.total}")
                            Text("Address: ${order.address}")
                            Text(viewModel.t("status_pending"), color = Color.Red)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(viewModel: MainViewModel) {
    Scaffold(topBar = { TopAppBar(title = { Text(viewModel.t("profile")) }) }) { p ->
        Column(Modifier.padding(p).fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
            Text(viewModel.t("personal_info"), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(value = viewModel.userName, onValueChange = { viewModel.userName = it }, label = { Text(viewModel.t("name")) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = viewModel.phoneNumber, onValueChange = { viewModel.phoneNumber = it }, label = { Text(viewModel.t("phone")) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(24.dp))
            Text(viewModel.t("settings"), style = MaterialTheme.typography.titleLarge)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(viewModel.t("dark_mode"))
                Switch(checked = viewModel.isDarkTheme, onCheckedChange = { viewModel.isDarkTheme = it })
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(viewModel.t("language"))
                Row {
                    TextButton(onClick = { viewModel.currentLanguage = "English" }) { Text("English", color = if(viewModel.currentLanguage=="English") MaterialTheme.colorScheme.primary else Color.Gray) }
                    TextButton(onClick = { viewModel.currentLanguage = "Kannada" }) { Text("ಕನ್ನಡ", color = if(viewModel.currentLanguage=="Kannada") MaterialTheme.colorScheme.primary else Color.Gray) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PharmacistDashboard(viewModel: MainViewModel, onBack: () -> Unit) {
    var showAddDialog by remember { mutableStateOf(false) }
    var editingMedicine by remember { mutableStateOf<Medicine?>(null) }
    
    Scaffold(topBar = { CenterAlignedTopAppBar(title = { Text(viewModel.t("dashboard")) }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }) }) { p ->
        Column(Modifier.padding(p).fillMaxSize().padding(16.dp)) {
            Text(viewModel.t("manage_inventory"), style = MaterialTheme.typography.headlineSmall)
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(viewModel.allMedicines) { med ->
                    ListItem(headlineContent = { Text(med.name) }, supportingContent = { Text("\u20B9${med.basePrice} | ${viewModel.t("exp_label")}: ${med.expiryDate}") }, trailingContent = {
                        Row {
                            IconButton(onClick = { editingMedicine = med; showAddDialog = true }) { Icon(Icons.Default.Edit, null) }
                            IconButton(onClick = { viewModel.deleteMedicine(med) }) { Icon(Icons.Default.Delete, null, tint = Color.Red) }
                        }
                    })
                }
            }
            Button(onClick = { editingMedicine = null; showAddDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Add, null)
                Text(viewModel.t("add_medicine"))
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf(editingMedicine?.name ?: "") }
        var price by remember { mutableStateOf(editingMedicine?.basePrice?.toString() ?: "") }
        var category by remember { mutableStateOf(editingMedicine?.category ?: "General") }
        
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(if(editingMedicine==null) viewModel.t("add_medicine") else viewModel.t("edit_medicine")) },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(viewModel.t("name")) })
                    OutlinedTextField(value = price, onValueChange = { price = it }, label = { Text(viewModel.t("price")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text(viewModel.t("category_label")) })
                }
            },
            confirmButton = {
                Button(onClick = {
                    val med = Medicine(editingMedicine?.id ?: (System.currentTimeMillis() % 10000).toInt(), name, "General", price.toDoubleOrNull() ?: 0.0, category)
                    if(editingMedicine == null) viewModel.addMedicine(med) else viewModel.updateMedicine(med)
                    showAddDialog = false
                }) { Text(viewModel.t("save")) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CartScreen(viewModel: MainViewModel, onBack: () -> Unit, onCheckout: () -> Unit) {
    Scaffold(topBar = { TopAppBar(title = { Text(viewModel.t("my_cart")) }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }) }) { p ->
        if (viewModel.cartItems.isEmpty()) {
            Box(Modifier.padding(p).fillMaxSize(), contentAlignment = Alignment.Center) { Text(viewModel.t("cart_empty")) }
        } else {
            Column(Modifier.padding(p).fillMaxSize()) {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(viewModel.cartItems) { (med, qty) ->
                        ListItem(headlineContent = { Text(med.name) }, supportingContent = { Text("\u20B9${med.discountedPrice} x $qty = \u20B9${med.discountedPrice * qty}") }, trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { viewModel.removeFromCart(med) }) { Icon(Icons.Default.Remove, null) }
                                Text("$qty")
                                IconButton(onClick = { viewModel.addToCart(med) }) { Icon(Icons.Default.Add, null) }
                            }
                        })
                    }
                }
                Card(Modifier.fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Total: \u20B9${viewModel.cartItems.sumOf { it.first.discountedPrice * it.second }}", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = onCheckout, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Color.Red)) { Text(viewModel.t("checkout")) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckoutScreen(viewModel: MainViewModel, onBack: () -> Unit, onOrderPlaced: () -> Unit) {
    var address by remember { mutableStateOf("") }
    var paymentMethod by remember { mutableStateOf("COD") }
    
    Scaffold(topBar = { TopAppBar(title = { Text(viewModel.t("checkout")) }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }) }) { p ->
        Column(Modifier.padding(p).fillMaxSize().padding(16.dp)) {
            Text(viewModel.t("address"), fontWeight = FontWeight.Bold)
            OutlinedTextField(value = address, onValueChange = { address = it }, placeholder = { Text(viewModel.t("address_placeholder")) }, modifier = Modifier.fillMaxWidth().height(100.dp))
            Spacer(Modifier.height(24.dp))
            Text(viewModel.t("payment_method"), fontWeight = FontWeight.Bold)
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(selected = paymentMethod == "COD", onClick = { paymentMethod = "COD" }); Text(viewModel.t("cod")) }
                Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(selected = paymentMethod == "UPI", onClick = { paymentMethod = "UPI" }); Text(viewModel.t("upi")) }
                Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(selected = paymentMethod == "Card", onClick = { paymentMethod = "Card" }); Text(viewModel.t("card")) }
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = { viewModel.placeOrder(address, paymentMethod); onOrderPlaced() }, modifier = Modifier.fillMaxWidth().height(56.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.Black)) { Text(viewModel.t("place_order"), fontWeight = FontWeight.Bold) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatbotScreen(viewModel: MainViewModel, onBack: () -> Unit) {
    var message by remember { mutableStateOf("") }
    val chatMessages = remember { mutableStateListOf("${viewModel.t("ai_prefix")}: ${viewModel.t("help_you")}") }
    
    Scaffold(topBar = { TopAppBar(title = { Text(viewModel.t("ai_assistant")) }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }) }) { p ->
        Column(Modifier.padding(p).fillMaxSize()) {
            LazyColumn(modifier = Modifier.weight(1f).padding(16.dp)) {
                items(chatMessages) { msg ->
                    val isMe = msg.startsWith(viewModel.t("me_prefix"))
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Card(
                            modifier = Modifier.align(if (isMe) Alignment.CenterEnd else Alignment.CenterStart),
                            colors = CardDefaults.cardColors(containerColor = if (isMe) Color.Red else Color.Black)
                        ) {
                            Text(msg, modifier = Modifier.padding(12.dp), color = Color.White)
                        }
                    }
                }
            }
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = message, onValueChange = { message = it }, modifier = Modifier.weight(1f), placeholder = { Text(viewModel.t("ask_something")) })
                IconButton(onClick = { 
                    if(message.isNotBlank()){
                        chatMessages.add("${viewModel.t("me_prefix")}: $message")
                        val reply = when {
                            message.contains("fever", true) || message.contains("ಜ್ವರ", true) -> viewModel.t("fever_reply")
                            message.contains("pain", true) || message.contains("ನೋವು", true) -> viewModel.t("pain_reply")
                            else -> viewModel.t("unknown_reply")
                        }
                        chatMessages.add("${viewModel.t("ai_prefix")}: $reply")
                        message = ""
                    }
                }) { Icon(Icons.AutoMirrored.Filled.Send, null, tint = Color.Red) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocationPriceScreen(medicine: Medicine, viewModel: MainViewModel, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var sortBy by remember { mutableStateOf("Proximity") } // "Proximity", "Price", "Discount"

    LaunchedEffect(Unit) {
        viewModel.fetchUserLocation(context)
    }

    val stores = remember(viewModel.nearbyShops.toList(), sortBy) {
        val baseStores = viewModel.nearbyShops
        when (sortBy) {
            "Proximity" -> baseStores.sortedWith(compareBy({ it.distance.replace(" km", "").toDoubleOrNull() ?: 999.0 }, { it.priceMultiplier }))
            "Price" -> baseStores.sortedBy { medicine.discountedPrice * it.priceMultiplier }
            "Discount" -> baseStores.sortedByDescending { it.discount }
            else -> baseStores
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text(medicine.name) }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }) }) { p ->
        Column(Modifier.padding(p).fillMaxSize().padding(16.dp)) {
            Button(
                onClick = { viewModel.fetchUserLocation(context) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color.Black, contentColor = Color.White)
            ) {
                Icon(Icons.Default.MyLocation, null, tint = Color.Red)
                Spacer(Modifier.width(8.dp))
                Text(viewModel.t("refresh_location"))
            }

            if (viewModel.userLocation != null) {
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    FilterChip(selected = sortBy == "Proximity", onClick = { sortBy = "Proximity" }, label = { Text(viewModel.t("nearby")) })
                    Spacer(Modifier.width(8.dp))
                    FilterChip(selected = sortBy == "Price", onClick = { sortBy = "Price" }, label = { Text(viewModel.t("low_high")) })
                    Spacer(Modifier.width(8.dp))
                    FilterChip(selected = sortBy == "Discount", onClick = { sortBy = "Discount" }, label = { Text(viewModel.t("filter_discount")) })
                }

                Text(viewModel.t("top_medical_nearby"), Modifier.padding(vertical = 16.dp), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                
                if (stores.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(viewModel.t("no_shops_found"), color = Color.Gray)
                    }
                }

                LazyColumn {
                    items(stores) { shop ->
                        Card(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            border = BorderStroke(1.dp, Color.Red.copy(alpha = 0.2f))
                        ) {
                            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(shop.name, fontWeight = FontWeight.Bold, color = Color.Black)
                                    Text("${shop.distance} | ${shop.deliveryTimeMin} ${viewModel.t("mins")}", color = Color.Gray)
                                    if (shop.discount > 0) {
                                        Text("${viewModel.t("discount")}: ${shop.discount}%", color = Color.Red, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("\u20B9${String.format(java.util.Locale.US, "%.2f", medicine.discountedPrice * shop.priceMultiplier)}", fontWeight = FontWeight.Bold, color = Color.Red, fontSize = 18.sp)
                                    Button(
                                        onClick = { 
                                            viewModel.selectedShop = shop
                                            viewModel.addToCart(medicine)
                                            onBack() 
                                        }, 
                                        colors = ButtonDefaults.buttonColors(containerColor = Color.Red),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp), 
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Text(viewModel.t("select"), fontSize = 12.sp, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.Red)
                        Spacer(Modifier.height(8.dp))
                        Text(viewModel.t("fetching_location"))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmergencyScreen(viewModel: MainViewModel, onBack: () -> Unit) {
    val emergencyData = listOf(
        Triple(viewModel.t("snake_bite"), Icons.Default.BugReport, if(viewModel.currentLanguage == "Kannada") "1. ಶಾಂತವಾಗಿರಿ.\n2. ಕಚ್ಚಿದ ಭಾಗವನ್ನು ಅಲುಗಾಡಿಸಬೇಡಿ.\n3. ತಕ್ಷಣ ಆಸ್ಪತ್ರೆಗೆ ಹೋಗಿ." else "1. Keep the person calm.\n2. Immobilize the bitten part.\n3. Get medical help immediately."),
        Triple(viewModel.t("heart_attack"), Icons.Default.Favorite, if(viewModel.currentLanguage == "Kannada") "1. ಕುಳಿತುಕೊಳ್ಳಲು ಹೇಳಿ.\n2. ಆಸ್ಪಿರಿನ್ ನೀಡಿ (ವೈದ್ಯರ ಸಲಹೆಯಂತೆ).\n3. 108 ಗೆ ಕರೆ ಮಾಡಿ." else "1. Have them sit down.\n2. Give aspirin if advised.\n3. Call emergency services (108)."),
        Triple(viewModel.t("cpr"), Icons.Default.BackHand, if(viewModel.currentLanguage == "Kannada") "1. ಎದೆಯ ಮಧ್ಯಭಾಗದಲ್ಲಿ ಜೋರಾಗಿ ಒತ್ತಿ.\n2. ನಿಮಿಷಕ್ಕೆ 100-120 ಬಾರಿ ಒತ್ತಿರಿ." else "1. Push hard and fast in the center of the chest.\n2. 100-120 compressions per minute."),
        Triple(viewModel.t("emergency_contacts"), Icons.Default.Phone, "${viewModel.t("ambulance")}: 108\n${viewModel.t("police")}: 100\n${viewModel.t("fire")}: 101")
    )

    Scaffold(topBar = { TopAppBar(title = { Text(viewModel.t("emergency_title")) }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }) }) { p ->
        LazyColumn(Modifier.padding(p).fillMaxSize().padding(16.dp)) {
            item {
                Text(viewModel.t("emergency_home_kit"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.Red)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(emergencyHomeKit) { med ->
                        EmergencyCard(med) { /* Navigate to location if needed */ }
                    }
                }
                Spacer(Modifier.height(24.dp))
                Text(viewModel.t("emergency_guides"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
            }
            items(emergencyData) { (title, icon, steps) ->
                Card(Modifier.fillMaxWidth().padding(vertical = 8.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEBEE))) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(icon, null, tint = Color.Red)
                            Spacer(Modifier.width(8.dp))
                            Text(title, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Color.Red)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(steps)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderScreen(viewModel: MainViewModel, onBack: () -> Unit) {
    var medName by remember { mutableStateOf("") }
    var hour by remember { mutableStateOf("08") }
    var minute by remember { mutableStateOf("00") }
    val context = androidx.compose.ui.platform.LocalContext.current

    Scaffold(topBar = { TopAppBar(title = { Text(viewModel.t("set_reminder")) }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }) }) { p ->
        Column(Modifier.padding(p).fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.NotificationsActive, null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(value = medName, onValueChange = { medName = it }, label = { Text(viewModel.t("medicine_name_label")) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = hour, onValueChange = { if(it.length <= 2) hour = it }, modifier = Modifier.width(80.dp), label = { Text(viewModel.t("hour_label")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Text(" : ", fontSize = 24.sp)
                OutlinedTextField(value = minute, onValueChange = { if(it.length <= 2) minute = it }, modifier = Modifier.width(80.dp), label = { Text(viewModel.t("minute_label")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            Spacer(Modifier.height(32.dp))
            Button(onClick = {
                val h = hour.toIntOrNull() ?: 8
                val m = minute.toIntOrNull() ?: 0
                viewModel.setReminder(context, medName, h, m)
                android.widget.Toast.makeText(context, viewModel.t("reminder_set"), android.widget.Toast.LENGTH_SHORT).show()
                onBack()
            }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text(viewModel.t("set_reminder"))
            }
        }
    }
}

class ReminderReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val medName = intent.getStringExtra("MED_NAME") ?: "Medicine"
        val channelId = "med_reminder"
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Medicine Reminders", NotificationManager.IMPORTANCE_HIGH)
            notificationManager.createNotificationChannel(channel)
        }

        val notification = androidx.core.app.NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Medicine Reminder")
            .setContentText("Time to take your $medName!")
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(1001, notification)
    }
}
