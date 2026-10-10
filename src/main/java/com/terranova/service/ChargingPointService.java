package com.terranova.service;

import com.terranova.dto.request.AdminRequests.PointRequest;
import com.terranova.dto.response.ChargingPointResponse;
import com.terranova.exception.ConflictException;
import com.terranova.exception.NotFoundException;
import com.terranova.model.Booking;
import com.terranova.model.ChargingPoint;
import com.terranova.model.PointStatus;
import com.terranova.repository.BookingRepository;
import com.terranova.repository.ChargingPointRepository;
import com.terranova.repository.StationRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/** Charging point listing and admin management. */
@Service
public class ChargingPointService {

    private final ChargingPointRepository pointRepository;
    private final StationRepository stationRepository;
    private final BookingRepository bookingRepository;
    private final Clock clock;

    public ChargingPointService(ChargingPointRepository pointRepository, StationRepository stationRepository,
                                BookingRepository bookingRepository, Clock clock) {
        this.pointRepository = pointRepository;
        this.stationRepository = stationRepository;
        this.bookingRepository = bookingRepository;
        this.clock = clock;
    }

    public List<ChargingPointResponse> listByStation(String stationId) {
        ensureStation(stationId);
        return pointRepository.findByStationIdOrderByPointNumberAsc(stationId).stream()
                .map(ChargingPointResponse::from).toList();
    }

    public ChargingPoint getPoint(String pointId) {
        return pointRepository.findById(pointId).orElseThrow(() -> NotFoundException.of("Charging point", pointId));
    }

    public ChargingPointResponse create(String stationId, PointRequest req) {
        ensureStation(stationId);
        String number = req.pointNumber().trim();
        if (pointRepository.existsByStationIdAndPointNumber(stationId, number)) {
            throw new ConflictException("Point number " + number + " already exists at this station");
        }
        ChargingPoint p = new ChargingPoint();
        p.setStationId(stationId);
        p.setPointNumber(number);
        p.setConnectorType(req.connectorType());
        p.setPowerKw(req.powerKw());
        p.setStatus(req.status() == null ? PointStatus.AVAILABLE : req.status());
        p.setCreatedAt(LocalDateTime.now(clock));
        return ChargingPointResponse.from(pointRepository.save(p));
    }

    public ChargingPointResponse update(String pointId, PointRequest req) {
        ChargingPoint p = getPoint(pointId);
        String number = req.pointNumber().trim();
        if (!number.equals(p.getPointNumber())
                && pointRepository.existsByStationIdAndPointNumber(p.getStationId(), number)) {
            throw new ConflictException("Point number " + number + " already exists at this station");
        }
        p.setPointNumber(number);
        p.setConnectorType(req.connectorType());
        p.setPowerKw(req.powerKw());
        if (req.status() != null) {
            p.setStatus(req.status());
        }
        return ChargingPointResponse.from(pointRepository.save(p));
    }

    public ChargingPointResponse updateStatus(String pointId, PointStatus status) {
        ChargingPoint p = getPoint(pointId);
        p.setStatus(status);
        return ChargingPointResponse.from(pointRepository.save(p));
    }

    /** Refuses (409) while the point still has upcoming active bookings. */
    public void delete(String pointId) {
        getPoint(pointId);
        if (bookingRepository.existsByPointIdAndStatusInAndEndTimeAfter(
                pointId, Booking.ACTIVE_STATUSES, LocalDateTime.now(clock))) {
            throw new ConflictException("Charging point has upcoming bookings; set it OUT_OF_SERVICE instead");
        }
        pointRepository.deleteById(pointId);
    }

    private void ensureStation(String stationId) {
        if (!stationRepository.existsById(stationId)) {
            throw NotFoundException.of("Station", stationId);
        }
    }
}
