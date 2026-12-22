package dev.gpsmock.ui

import org.maplibre.android.maps.Style

/** The base maps to choose from. All are free services that need no API key. */
enum class MapType(val label: String) {
    DEFAULT("Mặc định"),
    SATELLITE("Vệ tinh"),
    ROADS("Giao thông");

    fun style(): Style.Builder = when (this) {
        DEFAULT -> streets(detailed = true)
        SATELLITE -> satellite()
        ROADS -> streets(detailed = false)
    }

    /**
     * Photos with names on top. The names come from vector tiles, which need far fewer requests than
     * image overlays would, so the map appears sooner.
     */
    private fun satellite() = build(
        sources = rasterSource(
            "$ESRI/World_Imagery/MapServer/tile/{z}/{y}/{x}", 19, "Imagery © Esri, Maxar, Earthstar Geographics",
        ) + "," + NAMES_SOURCE,
        layers = RASTER_LAYER + "," +
            nameLayer(
                "roads", "transportation_name", "Noto Sans Regular", 12, "#FFFFFF", "#202020",
                extra = ""","symbol-placement":"line"""",
            ) + "," + places("#FFFFFF", "#202020"),
    )

    /**
     * Streets, water, parks and names, drawn from vector tiles. [detailed] adds buildings, house
     * numbers and places of interest.
     */
    private fun streets(detailed: Boolean): Style.Builder {
        val highway = """"motorway","trunk","primary""""
        val main = """"secondary","tertiary""""
        val street = """"minor","service""""
        return build(
            sources = NAMES_SOURCE,
            layers = listOfNotNull(
                """{"id":"land","type":"background","paint":{"background-color":"#E9E6DF"}}""",
                area("green", "landcover", "#C3E4B5", """,["match",["get","class"],["grass","wood"],true,false]"""),
                area("park", "park", "#C3E4B5"),
                area("water", "water", "#8FC6F0"),
                """{"id":"river","type":"line","source":"names","source-layer":"waterway",""" +
                    """"paint":{"line-color":"#8FC6F0","line-width":2}}""",
                if (detailed) BUILDINGS else null,
                // All outlines go below all fills, so that junctions join up.
                road("street-edge", street, "#A9AFB8", 1.0, 19.0, round = false),
                road("main-edge", main, "#B98A12", 3.0, 25.0),
                road("highway-edge", highway, "#B25E09", 4.5, 31.0),
                road("street-fill", street, "#FFFFFF", 0.5, 15.0, round = false),
                road("main-fill", main, "#FFD54F", 2.0, 21.0),
                road("highway-fill", highway, "#FFA238", 3.0, 26.0),
                nameLayer(
                    "roads", "transportation_name", "Noto Sans Bold", 13, "#1F2328", "#FFFFFF",
                    extra = ""","symbol-placement":"line"""",
                ),
                if (detailed) HOUSE_NUMBERS else null,
                if (detailed) pointsOfInterest("poi", 16.0, """["<=","rank",10]""") else null,
                if (detailed) pointsOfInterest("poi-more", 17.5, """[">","rank",10]""") else null,
                places("#30343A", "#FFFFFF"),
            ).joinToString(","),
        )
    }

    private fun area(id: String, sourceLayer: String, color: String, filter: String = ""): String {
        val where = if (filter.isEmpty()) "" else ""","filter":${filter.drop(1)}"""
        return """{"id":"$id","type":"fill","source":"names","source-layer":"$sourceLayer"$where,""" +
            """"paint":{"fill-color":"$color"}}"""
    }

    /** A road line that widens from [far] pixels at zoom 11 to [near] pixels at zoom 18. */
    private fun road(id: String, classes: String, color: String, far: Double, near: Double, round: Boolean = true) =
        """{"id":"$id","type":"line","source":"names","source-layer":"transportation",""" +
            """"filter":["match",["get","class"],[$classes],true,false],""" +
            (if (round) """"layout":{"line-cap":"round","line-join":"round"},""" else "") +
            """"paint":{"line-color":"$color","line-width":["interpolate",["exponential",1.6],["zoom"],11,$far,18,$near]}}"""

    /** Names of places, coloured by their kind. Laying out many of them makes zooming stutter. */
    private fun pointsOfInterest(id: String, minZoom: Double, filter: String) =
        """{"id":"$id","type":"symbol","source":"names","source-layer":"poi","minzoom":$minZoom,"filter":$filter,""" +
            """"layout":{"text-field":["get","name"],"text-font":["Noto Sans Regular"],"text-size":11,""" +
            """"text-max-width":8,"text-padding":8},""" +
            """"paint":{"text-halo-color":"#FFFFFF","text-halo-width":1.5,"text-color":["match",["get","class"],""" +
            """["hospital","pharmacy","doctors"],"#C5221F",["school","college","library"],"#7B5A2E",""" +
            """["restaurant","fast_food","cafe","bar"],"#B8560B",["shop","grocery","clothing_store"],"#1558B0",""" +
            """["park","garden"],"#2E7D32","#5F6368"]}}"""

    private fun places(color: String, halo: String) = nameLayer(
        "places", "place", "Noto Sans Bold", 14, color, halo,
        filter = ""","filter":["in","class","city","town","village","suburb","quarter","neighbourhood"]""",
    )

    private fun rasterSource(url: String, maxZoom: Int, attribution: String) =
        """"image":{"type":"raster","tiles":["$url"],"tileSize":256,"maxzoom":$maxZoom,"attribution":"$attribution"}"""

    private fun nameLayer(
        id: String, sourceLayer: String, font: String, size: Int, color: String, halo: String,
        extra: String = "", filter: String = "",
    ) = """{"id":"$id","type":"symbol","source":"names","source-layer":"$sourceLayer"$filter,""" +
        """"layout":{"text-field":["get","name"],"text-font":["$font"],"text-size":$size$extra},""" +
        """"paint":{"text-color":"$color","text-halo-color":"$halo","text-halo-width":1.5}}"""

    /** Glyphs are needed for the names and for the waypoint numbers. */
    private fun build(sources: String, layers: String): Style.Builder = Style.Builder().fromJson(
        """{"version":8,"glyphs":"https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",""" +
            """"sources":{$sources},"layers":[$layers]}"""
    )

    private companion object {
        const val ESRI = "https://server.arcgisonline.com/ArcGIS/rest/services"
        const val NAMES_SOURCE = """"names":{"type":"vector","url":"https://tiles.openfreemap.org/planet"}"""
        const val BUILDINGS = """{"id":"buildings","type":"fill","source":"names","source-layer":"building",""" +
            """"minzoom":15,"paint":{"fill-color":"#D8D2C6","fill-antialias":false}}"""
        const val HOUSE_NUMBERS = """{"id":"numbers","type":"symbol","source":"names","source-layer":"housenumber",""" +
            """"minzoom":18,"layout":{"text-field":["get","housenumber"],"text-font":["Noto Sans Regular"],"text-size":10},""" +
            """"paint":{"text-color":"#6B665C"}}"""

        const val RASTER_LAYER = """{"id":"image","type":"raster","source":"image"}"""
    }
}
