package com.terranova.service;

import com.terranova.dto.request.AdminRequests.StationRequest;
import com.terranova.dto.response.StationResponse;
import com.terranova.exception.ConflictException;
import com.terranova.exception.NotFoundException;
import com.terranova.model.ChargingPoint;
import com.terranova.model.Feedback;
import com.terranova.model.PointStatus;
import com.terranova.model.Station;
import com.terranova.model.StationStatus;
import com.terranova.repository.BookingRepository;
import com.terranova.repository.ChargingPointRepository;
import com.terranova.repository.FeedbackRepository;
import com.terranova.repository.StationRepository;
import com.terranova.util.GeoUtils;
import com.terranova.util.MoneyUtils;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.ComparisonOperators;
import org.springframework.data.mongodb.core.aggregation.ConditionalOperators;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Station catalogue: public search (with Haversine distance) and admin CRUD. */
@Service
public class StationService {

    private final StationRepository stationRepository;
    private final ChargingPointRepository pointRepository;
    private final FeedbackRepository feedbackRepository;
    private final BookingRepository bookingRepository;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public StationService(StationRepository stationRepository, ChargingPointRepository pointRepository,
                          FeedbackRepository feedbackRepository, BookingRepository bookingRepository,
                          MongoTemplate mongoTemplate, Clock clock) {
        this.stationRepository = stationRepository;
        this.pointRepository = pointRepository;
        this.feedbackRepository = feedbackRepository;
        this.bookingRepository = bookingRepository;
        this.mongoTemplate = mongoTemplate;
        this.clock = clock;
    }

    /**
     * Public search. Without an explicit {@code status} filter INACTIVE stations are hidden.
     * When lat and lng are both given, {@code distanceKm} is computed and results sorted nearest first.
     */
    public List<StationResponse> search(StationStatus status, String city, String q, Double lat, Double lng) {
        List<Criteria> criteria = new ArrayList<>();
        if (status != null) {
            criteria.add(Criteria.where("status").is(status));
        } else {
            criteria.add(Criteria.where("status").ne(StationStatus.INACTIVE));
        }
        if (city != null && !city.isBlank()) {
            criteria.add(Criteria.where("city").regex("^" + Pattern.quote(city.trim()) + "$", "i"));
        }
        if (q != null && !q.isBlank()) {
            String rx = Pattern.quote(q.trim());
            criteria.add(new Criteria().orOperator(
                    Criteria.where("name").regex(rx, "i"),
                    Criteria.where("address").regex(rx, "i"),
                    Criteria.where("city").regex(rx, "i")));
        }
        Query query = new Query(new Criteria().andOperator(criteria)).with(Sort.by("city", "name"));
        List<Station> stations = mongoTemplate.find(query, Station.class);
        List<StationResponse> result = toResponses(stations, lat, lng);
        if (lat != null && lng != null) {
            result = result.stream().sorted(Comparator.comparingDouble(StationResponse::distanceKm)).toList();
        }
        return result;
    }

    /** Admin view: every station regardless of status. */
    public List<StationResponse> findAll() {
        return toResponses(stationRepository.findAll(Sort.by("city", "name")), null, null);
    }

    public StationResponse get(String id) {
        return toResponses(List.of(getStation(id)), null, null).get(0);
    }

    public Station getStation(String id) {
        return stationRepository.findById(id).orElseThrow(() -> NotFoundException.of("Station", id));
    }

    public StationResponse create(StationRequest req) {
        Station station = new Station();
        apply(station, req);
        if (station.getStatus() == null) {
            station.setStatus(StationStatus.ACTIVE);
        }
        station.setCreatedAt(LocalDateTime.now(clock));
        return get(stationRepository.save(station).getId());
    }

    public StationResponse update(String id, StationRequest req) {
        Station station = getStation(id);
        StationStatus previous = station.getStatus();
        apply(station, req);
        if (station.getStatus() == null) {
            station.setStatus(previous);
        }
        stationRepository.save(station);
        return get(id);
    }

    public StationResponse updateStatus(String id, StationStatus status) {
        Station station = getStation(id);
        station.setStatus(status);
        stationRepository.save(station);
        return get(id);
    }

    /** Hard delete only when the station has no booking history; otherwise the admin must deactivate it. */
    public void delete(String id) {
        getStation(id);
        if (bookingRepository.existsByStationId(id)) {
            throw new ConflictException("Station has bookings and cannot be deleted; set its status to INACTIVE instead");
        }
        pointRepository.deleteByStationId(id);
        feedbackRepository.deleteByStationId(id);
        stationRepository.deleteById(id);
    }

    private void apply(Station s, StationRequest req) {
        s.setName(req.name().trim());
        s.setAddress(req.address().trim());
        s.setCity(req.city().trim());
        s.setLatitude(req.latitude());
        s.setLongitude(req.longitude());
        s.setPricePerKwh(MoneyUtils.round2(req.pricePerKwh()));
        s.setPricePerHour(MoneyUtils.round2(req.pricePerHour()));
        if (req.status() != null) {
            s.setStatus(req.status());
        }
        s.setAmenities(req.amenities());
        s.setOpeningHours(req.openingHours());
        s.setImageUrl(req.imageUrl() == null || req.imageUrl().isBlank() ? null : req.imageUrl().trim());
    }

    /** Builds responses, computing point counts and ratings with two aggregation pipelines (no N+1). */
    private List<StationResponse> toResponses(List<Station> stations, Double lat, Double lng) {
        if (stations.isEmpty()) {
            return List.of();
        }
        List<String> ids = stations.stream().map(Station::getId).toList();
        Map<String, int[]> pointStats = pointCounts(ids);
        Map<String, double[]> ratingStats = ratings(ids);
        boolean withDistance = lat != null && lng != null;
        return stations.stream().map(s -> {
            int[] pc = pointStats.getOrDefault(s.getId(), new int[]{0, 0});
            double[] rs = ratingStats.getOrDefault(s.getId(), new double[]{0, 0});
            Double distance = withDistance ? GeoUtils.haversineKm(lat, lng, s.getLatitude(), s.getLongitude()) : null;
            return StationResponse.from(s, pc[0], pc[1], rs[0], (int) rs[1], distance);
        }).toList();
    }

    /** stationId -> [totalPoints, availablePoints]. */
    private Map<String, int[]> pointCounts(Collection<String> stationIds) {
        Aggregation agg = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("stationId").in(stationIds)),
                Aggregation.group("stationId")
                        .count().as("total")
                        .sum(ConditionalOperators
                                .when(ComparisonOperators.valueOf("status").equalToValue(PointStatus.AVAILABLE.name()))
                                .then(1).otherwise(0)).as("available"));
        Map<String, int[]> map = new HashMap<>();
        for (Document d : mongoTemplate.aggregate(agg, ChargingPoint.class, Document.class)) {
            map.put(d.getString("_id"), new int[]{
                    ((Number) d.get("total")).intValue(), ((Number) d.get("available")).intValue()});
        }
        return map;
    }

    /** stationId -> [averageRating (1 decimal), ratingCount]. */
    private Map<String, double[]> ratings(Collection<String> stationIds) {
        Aggregation agg = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("stationId").in(stationIds)),
                Aggregation.group("stationId").avg("rating").as("avg").count().as("count"));
        Map<String, double[]> map = new HashMap<>();
        for (Document d : mongoTemplate.aggregate(agg, Feedback.class, Document.class)) {
            map.put(d.getString("_id"), new double[]{
                    MoneyUtils.round1(((Number) d.get("avg")).doubleValue()), ((Number) d.get("count")).doubleValue()});
        }
        return map;
    }
}
