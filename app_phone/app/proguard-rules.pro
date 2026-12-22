# MapLibre serialises GeoJSON with Gson reflection; without this the route, points and marker are not drawn.
-keep class org.maplibre.geojson.** { *; }
-keepattributes Signature, *Annotation*
