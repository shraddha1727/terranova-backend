package com.terranova.model;

import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** A single charger (connector) inside a station. Point numbers are unique per station. */
@Document("charging_points")
@CompoundIndex(name = "station_point_unique_idx", def = "{'stationId': 1, 'pointNumber': 1}", unique = true)
public class ChargingPoint extends BaseDocument {

    @Indexed
    private String stationId;

    private String pointNumber;
    private ConnectorType connectorType;
    private double powerKw;
    @Indexed
    private PointStatus status = PointStatus.AVAILABLE;

    public boolean isOutOfService() {
        return status == PointStatus.OUT_OF_SERVICE;
    }

    public String getStationId() { return stationId; }
    public void setStationId(String stationId) { this.stationId = stationId; }
    public String getPointNumber() { return pointNumber; }
    public void setPointNumber(String pointNumber) { this.pointNumber = pointNumber; }
    public ConnectorType getConnectorType() { return connectorType; }
    public void setConnectorType(ConnectorType connectorType) { this.connectorType = connectorType; }
    public double getPowerKw() { return powerKw; }
    public void setPowerKw(double powerKw) { this.powerKw = powerKw; }
    public PointStatus getStatus() { return status; }
    public void setStatus(PointStatus status) { this.status = status; }
}
