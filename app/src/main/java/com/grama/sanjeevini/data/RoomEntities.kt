package com.grama.sanjeevini.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.grama.sanjeevini.Medicine
import com.grama.sanjeevini.Order

@Entity(tableName = "medicines")
data class MedicineEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val recommendedFor: String,
    val basePrice: Double,
    val category: String,
    val expiryDate: String,
    val discountPercentage: Int,
    val imageUrl: String,
    val isLifeSaving: Boolean,
    val imageRes: Int? = null
) {
    fun toMedicine() = Medicine(id, name, recommendedFor, basePrice, category, expiryDate, discountPercentage, imageUrl, isLifeSaving, imageRes)
    
    companion object {
        fun fromMedicine(m: Medicine) = MedicineEntity(m.id, m.name, m.recommendedFor, m.basePrice, m.category, m.expiryDate, m.discountPercentage, m.imageUrl, m.isLifeSaving, m.imageRes)
    }
}

@Entity(tableName = "orders")
data class OrderEntity(
    @PrimaryKey val id: String,
    val itemsJson: String, // Simplified for this demo, would ideally use a relation or TypeConverter
    val total: Double,
    val address: String,
    val paymentMethod: String,
    val date: String
)

@Entity(tableName = "pharmacists")
data class PharmacistEntity(
    @PrimaryKey val id: String,
    val password: String,
    val name: String,
    val pharmacyName: String
)
