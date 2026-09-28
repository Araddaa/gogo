package com.gogo.model;
import java.util.List;
public record Place(long placeId, long regionId, String regionName, String provinceCode, String provinceName,
                    String name, String address, double latitude, double longitude,
                    String sourceCode, String externalId, String tagMappingVersion, List<String> themes) {}