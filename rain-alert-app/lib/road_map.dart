import 'package:flutter_map/flutter_map.dart';
import 'package:latlong2/latlong.dart';
import 'package:material_ui/material_ui.dart';

import 'design.dart';

/// All roads from Home to Work on a small map, the chosen one on top with its weather.
class RoadMap extends StatelessWidget {
  const RoadMap({super.key, required this.routes, required this.chosen});

  final List<dynamic> routes;
  final int chosen;

  static List<LatLng> _line(dynamic route) =>
      [for (final p in route['line']) LatLng((p[0] as num).toDouble(), (p[1] as num).toDouble())];

  static const weather = [C.amber, C.cloudDark, C.blue];

  @override
  Widget build(BuildContext context) {
    final lines = [for (final r in routes) _line(r)];
    final stops = routes[chosen]['stops'] as List;
    return Semantics(
      image: true,
      container: true,
      excludeSemantics: true,
      label: 'Map of your roads',
      child: ClipRRect(
        borderRadius: BorderRadius.circular(18),
        child: SizedBox(
          height: 220,
          child: IgnorePointer(
            child: FlutterMap(
              // A new key moves the map when Home or Work changes.
              key: ValueKey('${lines.first.first}${lines.first.last}${lines.length}'),
              options: MapOptions(
                initialCameraFit: CameraFit.coordinates(
                  coordinates: [for (final l in lines) ...l],
                  padding: const EdgeInsets.all(26),
                  maxZoom: 16, // without a limit, two equal points zoom in for ever and freeze the app
                ),
              ),
              children: [
                TileLayer(
                  urlTemplate: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
                  userAgentPackageName: 'com.rainalert.app',
                ),
                PolylineLayer(
                  polylines: [
                    for (final (i, l) in lines.indexed)
                      if (i != chosen) Polyline(points: l, strokeWidth: 4, color: const Color(0xFF7E93A6)),
                    Polyline(
                      points: lines[chosen],
                      strokeWidth: 6,
                      color: const Color(0xFF1F6FEB),
                      borderStrokeWidth: 2,
                      borderColor: Colors.white,
                    ),
                  ],
                ),
                MarkerLayer(
                  markers: [
                    for (final (i, s) in stops.indexed)
                      Marker(
                        point: LatLng((s['lat'] as num).toDouble(), (s['lon'] as num).toDouble()),
                        width: 30,
                        height: 30,
                        child: i == 0 || i == stops.length - 1
                            ? CircleAvatar(
                                backgroundColor: C.navy,
                                foregroundColor: Colors.white,
                                child: Icon(i == 0 ? Icons.trip_origin_rounded : Icons.location_on_rounded, size: 17),
                              )
                            : Center(
                                child: Container(
                                  width: 16,
                                  height: 16,
                                  decoration: BoxDecoration(
                                    color: weather[s['state'] as int],
                                    shape: BoxShape.circle,
                                    border: Border.all(color: Colors.white, width: 2.5),
                                  ),
                                ),
                              ),
                      ),
                  ],
                ),
                const Align(
                  alignment: Alignment.bottomRight,
                  child: ColoredBox(
                    color: Color(0xCCFFFFFF),
                    child: Padding(
                      padding: EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                      child: Text('© OpenStreetMap', style: TextStyle(fontSize: 11)),
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
