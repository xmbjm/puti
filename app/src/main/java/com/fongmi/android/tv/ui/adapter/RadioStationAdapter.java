package com.fongmi.android.tv.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.radio.RadioStation;
import com.fongmi.android.tv.utils.UrlUtil;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class RadioStationAdapter extends RecyclerView.Adapter<RadioStationAdapter.Holder> {

    public interface Listener {
        void onPlay(RadioStation station);
        void onFavorite(RadioStation station);
    }

    private final Listener listener;
    private final List<RadioStation> items = new ArrayList<>();
    private final Set<String> favoriteIds = new HashSet<>();
    private boolean favoriteVisible = true;

    public RadioStationAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setItems(List<RadioStation> stations) {
        items.clear();
        if (stations != null) items.addAll(stations);
        notifyDataSetChanged();
    }

    public int appendItems(List<RadioStation> stations) {
        if (stations == null || stations.isEmpty()) return 0;
        Set<String> seen = new HashSet<>();
        for (RadioStation item : items) {
            if (item != null && item.stationUuid != null && !item.stationUuid.trim().isEmpty()) seen.add(item.stationUuid);
        }
        int start = items.size();
        for (RadioStation station : stations) {
            if (station == null) continue;
            String uuid = station.stationUuid;
            if (uuid != null && !uuid.trim().isEmpty() && !seen.add(uuid)) continue;
            items.add(station);
        }
        int added = items.size() - start;
        if (added > 0) notifyItemRangeInserted(start, added);
        return added;
    }

    public void setFavoriteIds(Set<String> ids) {
        favoriteIds.clear();
        if (ids != null) favoriteIds.addAll(ids);
        notifyDataSetChanged();
    }

    public void setFavoriteVisible(boolean visible) {
        favoriteVisible = visible;
        notifyDataSetChanged();
    }

    public List<RadioStation> getItems() {
        return items;
    }

    public RadioStation getItem(int position) {
        return position >= 0 && position < items.size() ? items.get(position) : null;
    }

    public int indexOf(RadioStation station) {
        return items.indexOf(station);
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_radio_station, parent, false);
        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        RadioStation station = items.get(position);
        boolean favorite = station.stationUuid != null && favoriteIds.contains(station.stationUuid);
        holder.name.setText(station.getDisplayName());
        holder.details.setText(station.getSubtitle());
        holder.tags.setText(station.tags == null ? "" : station.tags);
        holder.tags.setVisibility(station.tags == null || station.tags.trim().isEmpty() ? View.GONE : View.VISIBLE);
        holder.favorite.setText(favorite ? R.string.radio_favorite_remove : R.string.radio_favorite_add);
        holder.favorite.setVisibility(favoriteVisible ? View.VISIBLE : View.GONE);
        holder.play.setText(R.string.radio_play);
        holder.icon.setContentDescription(station.getDisplayName());
        String favicon = station.favicon == null ? "" : station.favicon.trim();
        if (favicon.isEmpty()) {
            Glide.with(holder.icon).clear(holder.icon);
            holder.icon.setImageResource(R.drawable.ic_radio_station);
        } else {
            Glide.with(holder.icon)
                    .load(UrlUtil.convert(favicon))
                    .placeholder(R.drawable.ic_radio_station)
                    .error(R.drawable.ic_radio_station)
                    .circleCrop()
                    .into(holder.icon);
        }
        holder.icon.setOnClickListener(view -> listener.onPlay(station));
        holder.play.setOnClickListener(view -> listener.onPlay(station));
        holder.favorite.setOnClickListener(view -> listener.onFavorite(station));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView name;
        final TextView details;
        final TextView tags;
        final MaterialButton play;
        final MaterialButton favorite;

        Holder(@NonNull View itemView) {
            super(itemView);
            icon = itemView.findViewById(R.id.icon);
            name = itemView.findViewById(R.id.name);
            details = itemView.findViewById(R.id.details);
            tags = itemView.findViewById(R.id.tags);
            play = itemView.findViewById(R.id.play);
            favorite = itemView.findViewById(R.id.favorite);
        }
    }
}
