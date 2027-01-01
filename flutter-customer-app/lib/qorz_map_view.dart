import 'package:flutter/material.dart';
import 'package:latlong2/latlong.dart';
import 'package:maplibre_gl/maplibre_gl.dart' as ml;

/// Shared MapLibre vector-map surface used by every Customer map.
class QorzMapMarker {
  const QorzMapMarker({
    required this.id,
    required this.position,
    required this.color,
    this.radius = 8,
    this.isHero = false,
    this.bearing = 0,
  });

  final String id;
  final LatLng position;
  final Color color;
  final double radius;
  final bool isHero;
  final double bearing;
}

class QorzMapView extends StatefulWidget {
  const QorzMapView({
    super.key,
    required this.center,
    this.zoom = 13,
    this.markers = const [],
    this.route = const [],
    this.followMarkerId,
    this.onTap,
    this.interactive = true,
    this.recenterToken = 0,
    this.zoomDelta = 0,
    this.onCameraMove,
  });

  final LatLng center;
  final double zoom;
  final List<QorzMapMarker> markers;
  final List<LatLng> route;
  final String? followMarkerId;
  final ValueChanged<LatLng>? onTap;
  final bool interactive;
  final int recenterToken;
  final double zoomDelta;
  final ValueChanged<LatLng>? onCameraMove;

  static const styleUrl = 'https://tiles.openfreemap.org/styles/liberty';

  @override
  State<QorzMapView> createState() => _QorzMapViewState();
}

class _QorzMapViewState extends State<QorzMapView> {
  ml.MapLibreMapController? _controller;
  bool _styleReady = false;
  bool _syncing = false;
  bool _syncQueued = false;
  final Map<String, ml.Circle> _circles = {};
  final Map<String, ml.Symbol> _heroSymbols = {};
  ml.Line? _routeLine;
  LatLng? _lastFollowPosition;

  ml.LatLng _toMapLibre(LatLng point) => ml.LatLng(point.latitude, point.longitude);

  void _onMapCreated(ml.MapLibreMapController controller) {
    _controller = controller;
  }

  void _onStyleLoaded() {
    _styleReady = true;
    _syncAnnotations();
  }

  @override
  void didUpdateWidget(covariant QorzMapView oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (_styleReady) _syncAnnotations();
    final zoomChange = widget.zoomDelta - oldWidget.zoomDelta;
    if (_styleReady && zoomChange != 0) {
      final controller = _controller;
      if (controller != null && !controller.isDisposed) {
        controller.animateCamera(ml.CameraUpdate.zoomBy(zoomChange), duration: const Duration(milliseconds: 220));
      }
    }
    if (_styleReady && oldWidget.recenterToken != widget.recenterToken) {
      final controller = _controller;
      if (controller != null && !controller.isDisposed) {
        controller.animateCamera(
          ml.CameraUpdate.newLatLngZoom(_toMapLibre(widget.center), widget.zoom),
          duration: const Duration(milliseconds: 450),
        );
      }
    }
  }

  Future<void> _syncAnnotations() async {
    final controller = _controller;
    if (!_styleReady || controller == null || controller.isDisposed) return;
    if (_syncing) { _syncQueued = true; return; }
    _syncing = true;
    try {
      final activeIds = widget.markers.map((marker) => marker.id).toSet();
      for (final id in _circles.keys.toList()) {
        if (!activeIds.contains(id)) {
          final circle = _circles.remove(id);
          if (circle != null) await controller.removeCircle(circle);
        }
      }
      for (final id in _heroSymbols.keys.toList()) {
        if (!activeIds.contains(id)) {
          final symbol = _heroSymbols.remove(id);
          if (symbol != null) await controller.removeSymbol(symbol);
        }
      }

      for (final marker in widget.markers) {
        final geometry = _toMapLibre(marker.position);
        final color = '#${marker.color.value.toRadixString(16).padLeft(8, '0').substring(2)}';
        final existing = _circles[marker.id];
        if (existing == null) {
          _circles[marker.id] = await controller.addCircle(ml.CircleOptions(
            geometry: geometry,
            circleRadius: marker.isHero ? 12 : marker.radius,
            circleColor: color,
            circleStrokeWidth: marker.isHero ? 4 : 2,
            circleStrokeColor: '#FFFFFF',
            circleOpacity: 1,
          ));
        } else {
          await controller.updateCircle(existing, ml.CircleOptions(
            geometry: geometry,
            circleRadius: marker.isHero ? 12 : marker.radius,
            circleColor: color,
          ));
        }

        if (marker.isHero) {
          final symbol = _heroSymbols[marker.id];
          if (symbol == null) {
            _heroSymbols[marker.id] = await controller.addSymbol(ml.SymbolOptions(
              geometry: geometry,
              textField: '🚕',
              textSize: 22,
              textAnchor: 'center',
              textRotate: marker.bearing,
            ));
            await controller.setSymbolTextAllowOverlap(true);
            await controller.setSymbolTextIgnorePlacement(true);
          } else {
            await controller.updateSymbol(symbol, ml.SymbolOptions(
              geometry: geometry,
              textRotate: marker.bearing,
            ));
          }
          if (widget.followMarkerId == marker.id &&
              (_lastFollowPosition == null ||
               _lastFollowPosition!.latitude != marker.position.latitude ||
               _lastFollowPosition!.longitude != marker.position.longitude)) {
            _lastFollowPosition = marker.position;
            await controller.animateCamera(
              ml.CameraUpdate.newLatLngZoom(geometry, widget.zoom),
              duration: const Duration(milliseconds: 1800),
            );
          }
        }
      }

      if (widget.route.length > 1) {
        final geometry = widget.route.map(_toMapLibre).toList(growable: false);
        if (_routeLine == null) {
          _routeLine = await controller.addLine(ml.LineOptions(
            geometry: geometry,
            lineColor: '#FF6B00',
            lineWidth: 4,
            lineOpacity: .82,
          ));
        } else {
          await controller.updateLine(_routeLine!, ml.LineOptions(geometry: geometry));
        }
      } else if (_routeLine != null) {
        await controller.removeLine(_routeLine!);
        _routeLine = null;
      }
    } catch (_) {
      // A transient style reload must not interrupt the booking flow.
    } finally {
      _syncing = false;
      if (_syncQueued && mounted) {
        _syncQueued = false;
        WidgetsBinding.instance.addPostFrameCallback((_) => _syncAnnotations());
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    return ml.MapLibreMap(
      styleString: QorzMapView.styleUrl,
      initialCameraPosition: ml.CameraPosition(target: _toMapLibre(widget.center), zoom: widget.zoom),
      onMapCreated: _onMapCreated,
      onStyleLoadedCallback: _onStyleLoaded,
      onMapClick: widget.onTap == null
          ? null
          : (point, coordinates) => widget.onTap!(LatLng(coordinates.latitude, coordinates.longitude)),
      trackCameraPosition: widget.onCameraMove != null,
      onCameraMove: widget.onCameraMove == null ? null : (position) => widget.onCameraMove!(LatLng(position.target.latitude, position.target.longitude)),
      compassEnabled: false,
      rotateGesturesEnabled: widget.interactive,
      tiltGesturesEnabled: widget.interactive,
      scrollGesturesEnabled: widget.interactive,
      zoomGesturesEnabled: widget.interactive,
      myLocationEnabled: false,
    );
  }

  @override
  void dispose() {
    super.dispose();
  }
}
