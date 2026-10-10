package com.terranova.dto.response;

import com.terranova.model.ChargingPoint;
import com.terranova.model.ConnectorType;
import com.terranova.model.PointStatus;

public record ChargingPointResponse(
        String id,
        String stationId,
        String pointNumber,
        ConnectorType connectorType,
        double powerKw,
        PointStatus status) {

    public static ChargingPointResponse from(ChargingPoint p) {
        return new ChargingPointResponse(p.getId(), p.getStationId(), p.getPointNumber(),
                p.getConnectorType(), p.getPowerKw(), p.getStatus());
    }
}
