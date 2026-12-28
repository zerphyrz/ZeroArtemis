package com.limelight.grid;

import android.content.Context;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import com.limelight.PcView;
import com.limelight.R;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager;
import com.limelight.preferences.PreferenceConfiguration;

import java.util.Collections;
import java.util.Comparator;

public class PcGridAdapter extends GenericGridAdapter<PcView.ComputerObject> {

    public PcGridAdapter(Context context, PreferenceConfiguration prefs) {
        super(context, getLayoutIdForPreferences(prefs));
    }

    private static int getLayoutIdForPreferences(PreferenceConfiguration prefs) {
        return R.layout.pc_grid_item;
    }

    public void updateLayoutWithPreferences(Context context, PreferenceConfiguration prefs) {
        // This will trigger the view to reload with the new layout
        setLayoutId(getLayoutIdForPreferences(prefs));
    }

    public void addComputer(PcView.ComputerObject computer) {
        itemList.add(computer);
        sortList();
    }

    private void sortList() {
        Collections.sort(itemList, new Comparator<PcView.ComputerObject>() {
            @Override
            public int compare(PcView.ComputerObject lhs, PcView.ComputerObject rhs) {
                return lhs.details.name.toLowerCase().compareTo(rhs.details.name.toLowerCase());
            }
        });
    }

    public boolean removeComputer(PcView.ComputerObject computer) {
        return itemList.remove(computer);
    }

    @Override
    public void populateView(View parentView, ImageView imgView, TextView txtView, PcView.ComputerObject obj) {
        final ComputerDetails details = obj.details;
        final int status;
        final int color;
        if (details.state == ComputerDetails.State.UNKNOWN) {
            status = R.string.pc_status_searching;
            color = R.color.z_off;
        } else if (details.state == ComputerDetails.State.OFFLINE) {
            status = R.string.pc_status_offline;
            color = R.color.z_off;
        } else if (details.pairState != PairingManager.PairState.PAIRED) {
            status = R.string.pc_status_unpaired;
            color = R.color.z_warn;
        } else {
            status = details.runningGameId != 0 ? R.string.pc_status_running : R.string.pc_status_ready;
            color = R.color.z_ok;
        }

        final boolean online = details.state == ComputerDetails.State.ONLINE;
        imgView.setAlpha(online ? 1.0f : 0.4f);
        txtView.setAlpha(online ? 1.0f : 0.6f);
        txtView.setText(details.name);

        String statusText = context.getString(status);
        if (online && details.activeAddress != null) {
            statusText += " · " + details.activeAddress.address;
        }
        ((TextView) parentView.findViewById(R.id.pc_status)).setText(statusText);
        ((ImageView) parentView.findViewById(R.id.grid_overlay)).setColorFilter(context.getResources().getColor(color));
        parentView.findViewById(R.id.pc_more).setOnClickListener(v -> parentView.showContextMenu());
    }
}
