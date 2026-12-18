package com.somoscuidadores.pv.scheduling.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Filtros de calidad GPS para los km de un desplazamiento. Solo se cuentan puntos fiables:
 * <ul>
 *   <li>precisión de {@link #MAX_ACCURACY_M} m o mejor;</li>
 *   <li>hora coherente: dentro del desplazamiento y no en el futuro (margen de reloj {@link #CLOCK_SKEW});</li>
 *   <li>sin saltos imposibles: más de {@link #MAX_SPEED_KMH} km/h entre dos puntos;</li>
 *   <li>sin duplicados ni temblores: el mismo instante o menos de {@link #MIN_STEP_M} m no suman.</li>
 * </ul>
 * Un hueco de más de {@link #GAP} sin puntos (pantalla bloqueada, sin cobertura) se marca: la distancia en línea
 * recta de ese tramo se suma, pero los km GPS pueden quedarse cortos y la oficina debe revisarlos.
 * Los km GPS son un control: lo que se paga es la distancia de la ruta (regla de la empresa).
 */
public final class GpsTrack {

    public static final double MAX_ACCURACY_M = 50;
    public static final double MAX_SPEED_KMH = 150;
    public static final double MIN_STEP_M = 10;
    public static final Duration GAP = Duration.ofMinutes(3);
    public static final Duration CLOCK_SKEW = Duration.ofMinutes(2);
    private static final double EARTH_RADIUS_M = 6_371_008.8;

    private GpsTrack() {
    }

    public record Point(Instant at, double lat, double lng, double accuracyM) {
        boolean validCoordinates() {
            return Double.isFinite(lat) && Double.isFinite(lng) && lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180
                && !(lat == 0 && lng == 0) && Double.isFinite(accuracyM) && accuracyM >= 0;
        }
    }

    /**
     * @param accepted puntos que cuentan, en orden
     * @param addedKm  km sumados por esos puntos
     * @param rejected puntos descartados por calidad (precisión, hora, salto imposible)
     * @param gaps     tramos sin puntos de más de {@link #GAP}
     * @param last     último punto aceptado (para el siguiente lote)
     */
    public record Result(List<Point> accepted, double addedKm, int rejected, int gaps, Point last) {
    }

    /**
     * Filtra un lote de puntos a continuación de {@code last} (el último aceptado, o nulo al empezar).
     * @param from momento de inicio del desplazamiento (antes no se acepta nada)
     * @param now  hora del servidor (no se aceptan puntos en el futuro)
     */
    public static Result filter(Point last, List<Point> incoming, Instant from, Instant now) {
        List<Point> accepted = new ArrayList<>();
        double meters = 0;
        int rejected = 0;
        int gaps = 0;
        Point prev = last;
        List<Point> sorted = incoming.stream().sorted(Comparator.comparing(Point::at)).toList();
        for (Point p : sorted) {
            if (p == null || p.at() == null || !p.validCoordinates() || p.accuracyM() > MAX_ACCURACY_M
                || p.at().isBefore(from.minus(CLOCK_SKEW)) || p.at().isAfter(now.plus(CLOCK_SKEW))) {
                rejected++;
                continue;
            }
            if (prev == null) {
                accepted.add(p);
                prev = p;
                continue;
            }
            long millis = Duration.between(prev.at(), p.at()).toMillis();
            if (millis <= 0) {
                continue; // duplicado o desordenado respecto al último aceptado: no suma
            }
            double d = distanceMeters(prev, p);
            if (d < MIN_STEP_M) {
                continue; // parado o temblor del GPS: no suma ni se guarda
            }
            double kmh = d / (millis / 1000.0) * 3.6;
            if (kmh > MAX_SPEED_KMH) {
                rejected++; // salto imposible
                continue;
            }
            if (millis > GAP.toMillis()) {
                gaps++;
            }
            meters += d;
            accepted.add(p);
            prev = p;
        }
        return new Result(List.copyOf(accepted), meters / 1000.0, rejected, gaps, prev);
    }

    /** Distancia sobre la superficie terrestre (fórmula del haversine), en metros. */
    public static double distanceMeters(Point a, Point b) {
        double p1 = Math.toRadians(a.lat());
        double p2 = Math.toRadians(b.lat());
        double dp = p2 - p1;
        double dl = Math.toRadians(b.lng() - a.lng());
        double h = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1, Math.sqrt(h)));
    }
}
