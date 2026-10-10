package com.terranova.model;

import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;

/** A physical charging station containing one or more charging points. */
@Document("stations")
@CompoundIndex(name = "status_city_idx", def = "{'status': 1, 'city': 1}")
public class Station extends BaseDocument {

    private String name;
    private String address;

    @Indexed
    private String city;

    private double latitude;
    private double longitude;
    private double pricePerKwh;
    private double pricePerHour;

    @Indexed
    private StationStatus status = StationStatus.ACTIVE;

    private List<String> amenities = new ArrayList<>();
    private String openingHours;
    private String imageUrl;

    /** Only ACTIVE stations accept new bookings. */
    public boolean isBookable() {
        return status == StationStatus.ACTIVE;
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public double getLatitude() { return latitude; }
    public void setLatitude(double latitude) { this.latitude = latitude; }
    public double getLongitude() { return longitude; }
    public void setLongitude(double longitude) { this.longitude = longitude; }
    public double getPricePerKwh() { return pricePerKwh; }
    public void setPricePerKwh(double pricePerKwh) { this.pricePerKwh = pricePerKwh; }
    public double getPricePerHour() { return pricePerHour; }
    public void setPricePerHour(double pricePerHour) { this.pricePerHour = pricePerHour; }
    public StationStatus getStatus() { return status; }
    public void setStatus(StationStatus status) { this.status = status; }
    public List<String> getAmenities() { return amenities; }
    public void setAmenities(List<String> amenities) { this.amenities = amenities == null ? new ArrayList<>() : new ArrayList<>(amenities); }
    public String getOpeningHours() { return openingHours; }
    public void setOpeningHours(String openingHours) { this.openingHours = openingHours; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
}
