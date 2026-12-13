package com.rherale.centimo

import com.rherale.centimo.domain.DietaryFoodGroup
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.nutrition.FreshFoodNutritionCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreshFoodNutritionCatalogTest {

    @Test
    fun `recognizes real Spanish fresh items offline`() {
        val pineapple = FreshFoodNutritionCatalog.match(
            merchantName = "Consum",
            rawName = "PIÑA NAT. RODAJAS",
            normalizedName = "Piña natural en rodajas",
            category = ExpenseCategory.FRUTAS_VERDURAS
        )
        assertNotNull(pineapple)
        assertEquals(DietaryFoodGroup.FRUTAS, pineapple!!.foodGroup)
        assertEquals(1, pineapple.novaGroup)

        val artichoke = FreshFoodNutritionCatalog.match(
            merchantName = "Consum",
            rawName = "ALCACHOFA TROZ.CON",
            normalizedName = "Alcachofa troceada Consum",
            category = ExpenseCategory.FRUTAS_VERDURAS
        )
        assertNotNull(artichoke)
        assertEquals(DietaryFoodGroup.VERDURAS, artichoke!!.foodGroup)

        val chicken = FreshFoodNutritionCatalog.match(
            merchantName = "Lidl",
            rawName = "PECHUGA ENTERA FAMI.",
            normalizedName = "Pechuga de pollo entera familiar",
            category = ExpenseCategory.CARNICERIA_PESCADERIA
        )
        assertNotNull(chicken)
        assertEquals(DietaryFoodGroup.CARNES_BLANCAS_HUEVOS, chicken!!.foodGroup)

        val water = FreshFoodNutritionCatalog.match(
            merchantName = "Consum",
            rawName = "AGUA CONSUM 1,5L",
            normalizedName = "Agua mineral Consum 1,5L",
            category = ExpenseCategory.BEBIDAS
        )
        assertNotNull(water)
        assertEquals(DietaryFoodGroup.AGUA_BEBIDAS, water!!.foodGroup)
        assertTrue(water.healthScore >= 90)
    }

    @Test
    fun `rejects processed and prepared items so they go to Open Food Facts`() {
        val pizza = FreshFoodNutritionCatalog.match(
            merchantName = "Consum",
            rawName = "PIZZA BARBACOA CONS",
            normalizedName = "Pizza barbacoa Consum",
            category = ExpenseCategory.PLATOS_PREPARADOS
        )
        assertNull(pizza)

        val cachopo = FreshFoodNutritionCatalog.match(
            merchantName = "Carnes Varea",
            rawName = "CACHOPO",
            normalizedName = "Cachopo artesano",
            category = ExpenseCategory.CARNICERIA_PESCADERIA
        )
        assertNull(cachopo)

        val borek = FreshFoodNutritionCatalog.match(
            merchantName = "Carrefour Express",
            rawName = "BOREK QUESO",
            normalizedName = "Borek de queso",
            category = ExpenseCategory.PANADERIA_BOLLERIA
        )
        assertNull(borek)

        val tomatoSauce = FreshFoodNutritionCatalog.match(
            merchantName = "Consum",
            rawName = "T.FRIT.OLIV.CONS.P3",
            normalizedName = "Tomate frito con aceite de oliva",
            category = ExpenseCategory.DESPENSA_PASTA
        )
        assertNull(tomatoSauce)

        val nonFood = FreshFoodNutritionCatalog.match(
            merchantName = "Consum",
            rawName = "SAL LAVAV.DELTASAL",
            normalizedName = "Sal lavavajillas",
            category = ExpenseCategory.LIMPIEZA_HOGAR
        )
        assertNull(nonFood)
    }
}
