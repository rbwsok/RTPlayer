package su.rbws.rtplayer.datasource;

import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

import su.rbws.rtplayer.SoundItem;
import su.rbws.rtplayer.NetRadioBrowser;

// источник данных - интернет радио https://github.com/sfuhrm/radiobrowser4j
public class SoundSourceInternetRadio extends SoundSourceAbstract {

    NetRadioBrowser netRadioBrowser = new NetRadioBrowser();

    public SoundSourceInternetRadio() {

    }

    @Override
    public boolean isCanProcess(SoundItem item) {
        boolean result = false;
        switch (item.state) {
            case fiRadioRoot:
            case fiRadioCountry:
            case fiRadioStation:
            case fiRadioParentDirectory:
            case fiRadioStationParentDirectory:
                result = true;
            }

        return result;
    }

    @Override
    public boolean isCanProcess(String name) {
        boolean result = false;

        Uri u = Uri.parse(name);
        String s = u.getScheme();
        if (s != null && (s.equals("http") || s.equals("https")))
            result = true;

        return result;
    }

    @Override
    public SoundItem createDefaultItem(String name) {
        SoundItem result = new SoundItem();
        result.name = name;
        result.state = SoundItem.SourceItemType.fiRadioStation;
        return result;
    }

    private List<SoundItem> createViewableRootItems() {
        List<SoundItem> result = new ArrayList<>();

        SoundItem item;

        item = new SoundItem();
        item.name = "Интернет радио";
        item.location = "radiobrowser4j";
        item.state = SoundItem.SourceItemType.fiRadioRoot;
        result.add(item);

        item = new SoundItem();
        item.name = "Избранные станции";
        item.state = SoundItem.SourceItemType.fiRadioFavorites;
        result.add(item);

        return result;
    }

    @Override
    public List<SoundItem> createViewableItems(SoundItem parentItem) {
        if (parentItem == null)
            return createViewableRootItems();

        switch (parentItem.state) {
            case fiRadioRoot:
            case fiRadioStationParentDirectory:
                return createViewableCountryRadioItems();
            case fiRadioCountry:
                return loadStations(parentItem.location, 0);
        }

        List<SoundItem> result = new ArrayList<>();

        return result;
    }

    public static final int PAGE_SIZE = 50;

    public List<SoundItem> loadStations(String country, int offset) {
        if (!netRadioBrowser.getStations(country, offset, PAGE_SIZE))
            throw new IllegalStateException("Station lookup failed");

        List<SoundItem> result = new ArrayList<>();
        if (offset == 0)
            result.add(backItem(SoundItem.SourceItemType.fiRadioStationParentDirectory));

        netRadioBrowser.stations.forEach(station -> {
            SoundItem item = new SoundItem();
            item.name = station.getName() == null ? "" : station.getName();
            item.location = station.getUrlResolved() == null ? "" : station.getUrlResolved();
            item.state = SoundItem.SourceItemType.fiRadioStation;
            result.add(item);
        });
        return result;
    }

    private List<SoundItem> createViewableCountryRadioItems() {
        if (!netRadioBrowser.getCountryList())
            throw new IllegalStateException("Country lookup failed");
        List<SoundItem> result = new ArrayList<>();
        netRadioBrowser.countryCodes.forEach((code, count) -> {
            SoundItem item = new SoundItem();
            item.name = netRadioBrowser.getCountry(code);
            item.location = code;
            item.state = SoundItem.SourceItemType.fiRadioCountry;
            result.add(item);
        });
        result.sort(new SoundItem.RecyclerItemCountryNameComparator());
        result.add(0, backItem(SoundItem.SourceItemType.fiRadioParentDirectory));
        return result;
    }

    private SoundItem backItem(SoundItem.SourceItemType type) {
        SoundItem item = new SoundItem();
        item.name = "[ .. ]";
        item.location = "";
        item.state = type;
        return item;
    }

    @Override
    public void removeItem(SoundItem item) {

    }

}
