package com.fongmi.android.tv.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.fongmi.android.tv.bean.RadioFavorite;

import java.util.List;

@Dao
public interface RadioFavoriteDao {

    @Query("SELECT * FROM radio_favorites ORDER BY name COLLATE NOCASE")
    List<RadioFavorite> getAll();

    @Query("SELECT EXISTS(SELECT 1 FROM radio_favorites WHERE stationuuid = :stationUuid)")
    boolean exists(String stationUuid);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(RadioFavorite favorite);

    @Query("DELETE FROM radio_favorites WHERE stationuuid = :stationUuid")
    void delete(String stationUuid);
}
