package com.allergysafe.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "saved_venue")
public class SavedVenue {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "user_id", nullable = false)
  private AppUser user;

  @Column(name = "venue_name", nullable = false, length = 180)
  private String venueName;
  @Column(name = "venue_type", nullable = false, length = 120)
  private String venueType;
  @Column(name = "ai_analysis", nullable = false, length = 1000)
  private String aiAnalysis;
  @Column(name = "risk_level", nullable = false, length = 16)
  private String riskLevel;
  @Column(nullable = false, length = 280)
  private String address;
  @Column(nullable = false, length = 120)
  private String district;
  @Column(name = "maps_query", nullable = false, length = 280)
  private String mapsQuery;
  @Column(nullable = false, length = 1500)
  private String description;
  @Column(name = "safety_tips", nullable = false, length = 2000)
  private String safetyTips;
  @Column(name = "venue_key", nullable = false, length = 300)
  private String venueKey;
  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "safety_inference_summary", nullable = false, length = 500)
  private String safetyInferenceSummary = "";

  // Map provider fields (legacy DB column name retained for compatibility)
  @Column(name = "google_maps_url", nullable = false, length = 500)
  private String mapsUrl = "";
  @Column(name = "place_id", nullable = false, length = 200)
  private String placeId = "";
  @Column(nullable = false)
  private double lat = 0.0;
  @Column(nullable = false)
  private double lng = 0.0;
  @Column(nullable = false)
  private double rating = 0.0;
  @Column(name = "user_rating_count", nullable = false)
  private int userRatingCount = 0;

  public Long getId() { return id; }
  public AppUser getUser() { return user; }
  public void setUser(AppUser user) { this.user = user; }
  public String getVenueName() { return venueName; }
  public void setVenueName(String venueName) { this.venueName = venueName; }
  public String getVenueType() { return venueType; }
  public void setVenueType(String venueType) { this.venueType = venueType; }
  public String getAiAnalysis() { return aiAnalysis; }
  public void setAiAnalysis(String aiAnalysis) { this.aiAnalysis = aiAnalysis; }
  public String getRiskLevel() { return riskLevel; }
  public void setRiskLevel(String riskLevel) { this.riskLevel = riskLevel; }
  public String getAddress() { return address; }
  public void setAddress(String address) { this.address = address; }
  public String getDistrict() { return district; }
  public void setDistrict(String district) { this.district = district; }
  public String getMapsQuery() { return mapsQuery; }
  public void setMapsQuery(String mapsQuery) { this.mapsQuery = mapsQuery; }
  public String getDescription() { return description; }
  public void setDescription(String description) { this.description = description; }
  public String getSafetyTips() { return safetyTips; }
  public void setSafetyTips(String safetyTips) { this.safetyTips = safetyTips; }
  public String getVenueKey() { return venueKey; }
  public void setVenueKey(String venueKey) { this.venueKey = venueKey; }
  public Instant getCreatedAt() { return createdAt; }

  public String getSafetyInferenceSummary() { return safetyInferenceSummary; }
  public void setSafetyInferenceSummary(String safetyInferenceSummary) {
    this.safetyInferenceSummary = safetyInferenceSummary == null ? "" : safetyInferenceSummary;
  }
  public String getMapsUrl() { return mapsUrl; }
  public void setMapsUrl(String mapsUrl) { this.mapsUrl = mapsUrl == null ? "" : mapsUrl; }
  public String getPlaceId() { return placeId; }
  public void setPlaceId(String placeId) { this.placeId = placeId == null ? "" : placeId; }
  public double getLat() { return lat; }
  public void setLat(double lat) { this.lat = lat; }
  public double getLng() { return lng; }
  public void setLng(double lng) { this.lng = lng; }
  public double getRating() { return rating; }
  public void setRating(double rating) { this.rating = rating; }
  public int getUserRatingCount() { return userRatingCount; }
  public void setUserRatingCount(int userRatingCount) { this.userRatingCount = userRatingCount; }
}
