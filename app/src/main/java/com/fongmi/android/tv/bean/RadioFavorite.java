package com.fongmi.android.tv.bean;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

import com.fongmi.android.tv.radio.RadioStation;

@Entity(tableName = "radio_favorites")
public class RadioFavorite {

    @PrimaryKey
    @NonNull
    @ColumnInfo(name = "stationuuid")
    public String stationuuid = "";

    @NonNull
    public String name = "";

    public String favicon;

    public String country;

    public String state;

    @ColumnInfo(name = "countrycode")
    public String countrycode;

    public String language;

    public String tags;

    public String codec;

    public int bitrate;

    public RadioFavorite() {
    }

    public RadioFavorite(@NonNull RadioStation station) {
        stationuuid = station.stationUuid == null ? "" : station.stationUuid;
        name = station.name == null ? "" : station.name;
        favicon = station.favicon;
        country = station.country;
        state = station.state;
        countrycode = station.countryCode;
        language = station.language;
        tags = station.tags;
        codec = station.codec;
        bitrate = station.bitrate;
    }

    public RadioStation toStation() {
        RadioStation station = new RadioStation();
        station.stationUuid = stationuuid;
        station.name = name;
        station.favicon = favicon;
        station.country = country;
        station.state = state;
        station.countryCode = countrycode;
        station.language = language;
        station.tags = tags;
        station.codec = codec;
        station.bitrate = bitrate;
        return station;
    }
}
