package com.dauvalter.mapflare.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ClusterIndexTest {
    private data class Bike(val id: String, val position: LatLng)

    private val berlin = LatLng(52.52, 13.40)

    private fun bike(id: String, east: Double = 0.0) = Bike(id, berlin.copy(longitude = berlin.longitude + east))

    private fun index(vararg bikes: Bike, minClusterSize: Int = 2) =
        ClusterIndex(bikes.toList(), Bike::id, Bike::position, minClusterSize = minClusterSize)

    private fun view(zoom: Double, target: LatLng = berlin, tilt: Double = 0.0) =
        ClusterViewport.of(CameraPosition(target, zoom, tilt = tilt), width = 400.0, height = 800.0)

    private fun <T> List<ClusterNode<T>>.itemCount() = sumOf {
        when (it) {
            is Cluster -> it.size
            is ClusterItem -> 1
        }
    }

    @Test
    fun closeItemsMergeAndSplitAtTheExpansionZoom() {
        // 0.01 degrees are 60 dp at a zoom of about 13.04.
        val index = index(bike("a"), bike("b", east = 0.01))
        val cluster = assertIs<Cluster<Bike>>(index.query(view(13.0)).single())
        assertEquals(2, cluster.size)
        assertEquals(listOf("a", "b"), cluster.items.map { it.id })
        assertEquals(13.405, cluster.position.longitude, 1e-9)
        assertEquals(14.0, cluster.expansionZoom)
        assertTrue(index.query(view(cluster.expansionZoom)).all { it is ClusterItem })
        assertTrue(index.query(view(cluster.expansionZoom - 1e-4)).all { it is ClusterItem })
    }

    @Test
    fun identicalPositionsSplitBeyondTheMaximum() {
        val index = index(bike("a"), bike("b"))
        assertEquals(18.0, assertIs<Cluster<Bike>>(index.query(view(17.9)).single()).expansionZoom)
        assertEquals(2, index.query(view(18.0)).size)
        assertEquals(2, index.query(view(22.0)).size)
    }

    @Test
    fun smallGroupsStayApartBelowTheMinimumSize() {
        val index = index(bike("a"), bike("b"), minClusterSize = 3)
        assertEquals(2, index.query(view(5.0)).size)
    }

    @Test
    fun orderOfItemsDoesNotMatter() {
        val bikes = randomBikes(200)
        val one = ClusterIndex(bikes, Bike::id, Bike::position).query(view(11.0))
        val two = ClusterIndex(bikes.shuffled(Random(1)), Bike::id, Bike::position).query(view(11.0))
        assertEquals(one.map { it.id to it.position }, two.map { it.id to it.position })
    }

    @Test
    fun clusterKeepsItsIdWhenItGrows() {
        val before = index(bike("a"), bike("b")).query(view(10.0)).single()
        val after = index(bike("a"), bike("b"), bike("c", east = 0.0001)).query(view(10.0)).single()
        assertEquals(before.id, after.id)
    }

    @Test
    fun everyItemIsShownOnceAtEveryZoom() {
        val index = ClusterIndex(randomBikes(1000), Bike::id, Bike::position)
        for (zoom in 0..10) {
            val shown = index.query(view(zoom.toDouble()))
            assertEquals(1000, shown.itemCount(), "at zoom $zoom")
            assertEquals(shown.size, shown.map { it.id }.toSet().size)
            for (cluster in shown) if (cluster is Cluster) assertEquals(cluster.size, cluster.items.size)
        }
    }

    @Test
    fun onlyTheSurroundingsAreReturned() {
        val index = index(bike("here"), bike("there", east = 5.0))
        assertEquals(listOf("here"), index.query(view(12.0)).map { it.id })
        assertEquals(2, index.query(view(6.0)).size)
    }

    @Test
    fun tiltedViewsReachFarther() {
        val index = index(bike("a", east = 0.2))
        assertEquals(0, index.query(view(13.0)).size)
        assertEquals(1, index.query(view(13.0, tilt = 60.0)).size)
    }

    @Test
    fun viewAcrossTheAntimeridianSeesBothSides() {
        val bikes = listOf(Bike("east", LatLng(0.0, 179.9)), Bike("west", LatLng(0.0, -179.9)))
        val index = ClusterIndex(bikes, Bike::id, Bike::position)
        for (side in listOf(179.95, -179.95)) {
            assertEquals(2, index.query(view(10.0, LatLng(0.0, side))).size, "from $side")
        }
    }

    @Test
    fun smallMovementsKeepTheViewport() {
        val moved = berlin.copy(longitude = berlin.longitude + 1e-6)
        assertEquals(view(12.0), view(12.3, moved))
    }

    @Test
    fun emptyIndexIsFine() {
        assertEquals(emptyList(), index().query(view(3.0)))
    }

    private fun randomBikes(count: Int): List<Bike> {
        val random = Random(42)
        return List(count) {
            Bike("$it", LatLng(52.4 + random.nextDouble() * 0.2, 13.2 + random.nextDouble() * 0.4))
        }
    }
}
