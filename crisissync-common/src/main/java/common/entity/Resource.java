package common.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

public abstract class Resource implements Serializable {
    private static final long serialVersionUID = 1L;

    protected int resourceId;
    protected int currentStationId;
    protected String locationCoords;
    protected LocalDateTime lastStatusUpdate;
    protected int version;

    public Resource() {
    }

    public Resource(int resourceId, int currentStationId, String locationCoords,
                    LocalDateTime lastStatusUpdate, int version) {
        this.resourceId = resourceId;
        this.currentStationId = currentStationId;
        this.locationCoords = locationCoords;
        this.lastStatusUpdate = lastStatusUpdate;
        this.version = version;
    }

    public abstract boolean isAvailable();

    public int getResourceId() {
        return resourceId;
    }

    public void setResourceId(int resourceId) {
        this.resourceId = resourceId;
    }

    public int getCurrentStationId() {
        return currentStationId;
    }

    public void setCurrentStationId(int currentStationId) {
        this.currentStationId = currentStationId;
    }

    public String getLocationCoords() {
        return locationCoords;
    }

    public void setLocationCoords(String locationCoords) {
        this.locationCoords = locationCoords;
    }

    public LocalDateTime getLastStatusUpdate() {
        return lastStatusUpdate;
    }

    public void setLastStatusUpdate(LocalDateTime lastStatusUpdate) {
        this.lastStatusUpdate = lastStatusUpdate;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }
}