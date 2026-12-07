package su.rbws.rtplayer;

import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.Context;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.widget.Toolbar;
import androidx.core.view.ViewCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.support.v4.media.session.PlaybackStateCompat;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.SeekBar;
import android.widget.Space;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.Future;

import su.rbws.rtplayer.datasource.SoundSourceManager;
import su.rbws.rtplayer.datasource.SoundSourceInternetRadio;

import su.rbws.rtplayer.preference.PreferencesActivity;
import su.rbws.rtplayer.service.soundplayer.SoundSystemAbstract;

public class MainActivity extends AppCompatActivity implements View.OnClickListener, IDialogButtonInterface {
    RecyclerView filesRecyclerView;
    ImageView shuffleLeft, shuffleRight, shuffleUp, shuffleDown;
    ImageView playPauseImageView, nextSoundImageView, prevSoundImageView;
    TextView positionTextView, durationSoundTextView;
    SeekBar soundSeekBar;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Future<?> browserRequest;
    private int browserGeneration;
    private SoundItem browserFolder;
    private int stationOffset;
    private boolean moreStations;
    private boolean started;
    private boolean seeking;
    private String primaryRoot;
    private String secondaryRoot;

    private final BroadcastReceiver mediaReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            RTApplication.getSoundSourceManager().metadataExtractor.invalidate();
            if (browserFolder == null || intent.getData() == null)
                return;
            String volume = intent.getData().getPath();
            String folder = browserFolder.state == SoundItem.SourceItemType.fiParentDirectory
                    ? browserFolder.location : browserFolder.getFullName();
            if (FileUtils.isInsideDirectory(volume, FileUtils.includePathDelimiter(folder))) {
                if (Intent.ACTION_MEDIA_MOUNTED.equals(intent.getAction()))
                    openFolder(browserFolder);
                else
                    showRoot();
            }
        }
    };
    SoundsRecyclerAdapter adapter;

    MediaServiceLink serviceLink;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // расположение activity на дисплее
        // -- 288 -- 1536 -- 96 --

        if (!PermissionUtils.hasPermissions(this))
            PermissionUtils.requestPermissions(this);

        serviceLink = new MediaServiceLink(this,
                new MediaServiceLink.IMediaServiceLinkInterface() {
                    @Override
                    public void onServiceConnect() {
                        if (serviceLink.isMediaServiceReady()) {
                            serviceLink.getMediaButtonsMapper();
                            if (serviceLink.getCurrentPlayedSound().isEmpty())
                                applyNoShowPreferences();
                            firstStart = false;
                            refreshProgress();
                        }
                    }

                    @Override
                    public void onPlaybackStateChanged(PlaybackStateCompat state) {
                        updateUI(state);
                    }
                }
        );

        EdgeToEdge.enable(this);

        setContentView(R.layout.activity_main);

        setupUIElements();
        filesRecyclerView.setAdapter(adapter);
        filesRecyclerView.addOnScrollListener(scrollListener);
        showRoot();

        applyPreferences();

        setVolumeControlStream(AudioManager.STREAM_MUSIC);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {

            v.setPadding(RTApplication.ScreenAuto.PADDING_LEFT,
                    RTApplication.ScreenAuto.PADDING_TOP,
                    RTApplication.ScreenAuto.PADDING_RIGHT,
                    RTApplication.ScreenAuto.PADDING_BOTTOM
                    );

            return insets;
        });
    }

    BroadcastReceiver broadcastReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, @NonNull Intent intent ) {
            String action = intent.getAction();
            if (action == null)
                return;
            // уведомление от службы об окончании воспроизведения трека
/*            if (intent.getAction().equals(SoundSystemAbstract.ACTION_SOUNDCOMPLETE)) {

            }*/

            // уведомление от службы о старте трека
            if (action.equals(SoundSystemAbstract.ACTION_PLAYFILE)) {
                if (serviceLink.isMediaServiceReady()) {
                    if (RTApplication.getSoundSourceManager().isFile(serviceLink.getCurrentPlayedSound())) {
                        // seek bar
                        long position, duration;
                        position = serviceLink.getPosition();
                        duration = serviceLink.getDuration();
                        positionTextView.setText(timeFormat(position));
                        durationSoundTextView.setText(timeFormat(duration));
                        soundSeekBar.setMin(0);
                        soundSeekBar.setMax((int) duration);
                        soundSeekBar.setProgress((int) position);

                        // рекуклер
                        int selPosition = adapter.getCurrentPosition();
                        if (selPosition >= 0) {
                            LinearLayoutManager lm = (LinearLayoutManager) filesRecyclerView.getLayoutManager();
                            if (lm != null)
                                lm.scrollToPosition(selPosition);
                        }
                    }
                    else {
                        clearSeekBar();

                        // рекуклер
                        int selPosition = adapter.getCurrentPosition();
                        if (selPosition >= 0) {
                            LinearLayoutManager lm = (LinearLayoutManager) filesRecyclerView.getLayoutManager();
                            if (lm != null)
                                lm.scrollToPosition(selPosition);
                        }
                    }
                }
            }
        }
    };

    @Override
    protected void onResume() {
        super.onResume();

        Log.i("rtplayer_tag", "onResume");

        applyPreferences();

        String primary = RTApplication.getPreferencesData().getBaseDirectory();
        String secondary = RTApplication.getPreferencesData().getAdditionalDirectory();
        if (!primary.equals(primaryRoot) || !secondary.equals(secondaryRoot)) {
            primaryRoot = primary;
            secondaryRoot = secondary;
            showRoot();
        }
        ui.post(progressTick);

        IntentFilter filter = new IntentFilter();
        filter.addAction(SoundSystemAbstract.ACTION_SOUNDCOMPLETE); // Можно добавить больше действий
        filter.addAction(SoundSystemAbstract.ACTION_PLAYFILE);

<<<<<<< HEAD
        ContextCompat.registerReceiver(this, broadcastReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);

=======
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            registerReceiver(broadcastReceiver, filter, Context.RECEIVER_EXPORTED);
        else
            registerReceiver(broadcastReceiver, filter);
        
        firstResume = false;
>>>>>>> 63ebc4c0e1aa9347358e1674b50f6e0d4302ee87
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(progressTick);
        RTApplication.getPreferencesData().putAllPreferences();
        super.onPause();

        Log.i("rtplayer_tag", "onPause");

        unregisterReceiver(broadcastReceiver);
    }

    int z;

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (requestCode == 3) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (PermissionUtils.hasPermissions(this)) {
                    z = 1;
                } else {
                    z = 0;
                }
            }
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                                     @NonNull int[] grantResults) {
        if (requestCode == 3) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                z = 1;
            } else {
                z = 0;
            }
        }
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    private void setupUIElements() {
        filesRecyclerView = findViewById(R.id.SelectFolderRecyclerView);
        filesRecyclerView.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false));

        adapter = new SoundsRecyclerAdapter(this, this);
        adapter.recyclerView = filesRecyclerView;

        View.OnClickListener shuffleClick = v -> {
            int shuffle = RTApplication.getPreferencesData().getShuffleMode();
            shuffle = shuffle ^ 1;
            RTApplication.getPreferencesData().setShuffleMode(shuffle);

            showShuffleIcon();
        };

        ImageView optionsLeft, optionsRight, optionsUp, optionsDown;
        ImageView backLeftImageView, backRightImageView, backUpImageView, backDownImageView;
        ImageView backFolderLeft, backFolderRight, backFolderUp, backFolderDown;
        ImageView topFolderLeft, topFolderRight, topFolderUp, topFolderDown;

        shuffleLeft = findViewById(R.id.shuffle_left);
        shuffleLeft.setOnClickListener(shuffleClick);
        shuffleRight = findViewById(R.id.shuffle_right);
        shuffleRight.setOnClickListener(shuffleClick);
        shuffleUp = findViewById(R.id.shuffle_up);
        shuffleUp.setOnClickListener(shuffleClick);
        shuffleDown = findViewById(R.id.shuffle_down);
        shuffleDown.setOnClickListener(shuffleClick);

        View.OnClickListener optionsClick = v -> {
            Intent intent = new Intent(RTApplication.getContext(), PreferencesActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        };

        optionsLeft = findViewById(R.id.options_left);
        optionsLeft.setOnClickListener(optionsClick);
        optionsRight = findViewById(R.id.options_right);
        optionsRight.setOnClickListener(optionsClick);
        optionsUp = findViewById(R.id.options_up);
        optionsUp.setOnClickListener(optionsClick);
        optionsDown = findViewById(R.id.options_down);
        optionsDown.setOnClickListener(optionsClick);

        View.OnClickListener imageExitClick = v -> {
            RTApplication.getPreferencesData().putAllPreferences();
            exitProgram();
        };

        backLeftImageView = findViewById(R.id.back_left);
        backLeftImageView.setOnClickListener(imageExitClick);
        backRightImageView = findViewById(R.id.back_right);
        backRightImageView.setOnClickListener(imageExitClick);
        backUpImageView = findViewById(R.id.back_up);
        backUpImageView.setOnClickListener(imageExitClick);
        backDownImageView = findViewById(R.id.back_down);
        backDownImageView.setOnClickListener(imageExitClick);

        View.OnClickListener imageBackFolderClick = v -> {
            List<SoundItem> rows = RTApplication.getSoundSourceManager().getViewableList();
            if (!rows.isEmpty()) {
                SoundItem item = rows.get(0);
                switch (item.state) {
                    case fiParentDirectory:
                    case fiRadioStationParentDirectory:
                    case fiRadioParentDirectory:
                        openFolder(item);
                        break;
                    default:
                        break;
                }
            }
        };

        backFolderLeft = findViewById(R.id.back_folder_left);
        backFolderLeft.setOnClickListener(imageBackFolderClick);
        backFolderRight = findViewById(R.id.back_folder_right);
        backFolderRight.setOnClickListener(imageBackFolderClick);
        backFolderUp = findViewById(R.id.back_folder_up);
        backFolderUp.setOnClickListener(imageBackFolderClick);
        backFolderDown = findViewById(R.id.back_folder_down);
        backFolderDown.setOnClickListener(imageBackFolderClick);

        View.OnClickListener imageTopFolderClick = v -> showRoot();

        topFolderLeft = findViewById(R.id.top_folder_left);
        topFolderLeft.setOnClickListener(imageTopFolderClick);
        topFolderRight = findViewById(R.id.top_folder_right);
        topFolderRight.setOnClickListener(imageTopFolderClick);
        topFolderUp = findViewById(R.id.top_folder_up);
        topFolderUp.setOnClickListener(imageTopFolderClick);
        topFolderDown = findViewById(R.id.top_folder_down);
        topFolderDown.setOnClickListener(imageTopFolderClick);

        View.OnClickListener imagePlayerClick = v -> {
            if (v == playPauseImageView) {
                if (serviceLink.isMediaServiceReady()) {
                    switch (serviceLink.getState()) {
                        case PlaybackStateCompat.STATE_NONE:
                        case PlaybackStateCompat.STATE_STOPPED:
                        case PlaybackStateCompat.STATE_ERROR:
                        case PlaybackStateCompat.STATE_PAUSED: {
                            serviceLink.resume();
                            break;
                        }
                        case PlaybackStateCompat.STATE_BUFFERING:
                        case PlaybackStateCompat.STATE_PLAYING: {
                            serviceLink.pause();
                            break;
                        }
                    }
                }
            }
            else
            if (v == nextSoundImageView) {
                serviceLink.nextSound();
            }
            else
            if (v == prevSoundImageView) {
                serviceLink.prevSound();
            }
        };

        playPauseImageView = findViewById(R.id.PlayPauseImageView);
        playPauseImageView.setOnClickListener(imagePlayerClick);
        nextSoundImageView = findViewById(R.id.NextSoundImageView);
        nextSoundImageView.setOnClickListener(imagePlayerClick);
        prevSoundImageView = findViewById(R.id.PrevSoundImageView);
        prevSoundImageView.setOnClickListener(imagePlayerClick);

        positionTextView = findViewById(R.id.PositionTextView);
        durationSoundTextView = findViewById(R.id.DurationTextView);

        SeekBar.OnSeekBarChangeListener seekBarChangeListener = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (serviceLink.isMediaServiceReady() && fromUser)
                    serviceLink.setPosition(progress);

                positionTextView.setText(timeFormat(progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                seeking = true;

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                seeking = false;
                if (serviceLink.isMediaServiceReady()) {
                    int progress = seekBar.getProgress();
                    serviceLink.setPosition(progress);
                    positionTextView.setText(timeFormat(progress));
                }
            }
        };

        soundSeekBar = findViewById(R.id.SoundSeekBar);
        soundSeekBar.setOnSeekBarChangeListener(seekBarChangeListener);
        soundSeekBar.setProgressDrawable(AppCompatResources.getDrawable(RTApplication.getContext(), R.drawable.seekbar));

    }

    public void exitProgram() {
        serviceLink.stop();
        finishAndRemoveTask();
    }

    void showShuffleIcon() {
        Drawable drawable = AppCompatResources.getDrawable(RTApplication.getContext(), R.drawable.ic_shuffle_off);
        int shuffle = RTApplication.getPreferencesData().getShuffleMode();
        if (shuffle != 0)
            drawable = AppCompatResources.getDrawable(RTApplication.getContext(), R.drawable.ic_shuffle_on);
        shuffleLeft.setImageDrawable(drawable);
        shuffleRight.setImageDrawable(drawable);
        shuffleUp.setImageDrawable(drawable);
        shuffleDown.setImageDrawable(drawable);
    }

    void clearSeekBar() {
        positionTextView.setText(timeFormat(0));
        durationSoundTextView.setText(timeFormat(0));
        soundSeekBar.setMin(0);
        soundSeekBar.setMax(0);
        soundSeekBar.setProgress(0);
    }

    void updateUI(@NonNull PlaybackStateCompat state) {
        Drawable drawable = null;

        switch (state.getState()) {
            case PlaybackStateCompat.STATE_ERROR:
            case PlaybackStateCompat.STATE_NONE:
            case PlaybackStateCompat.STATE_STOPPED:
                drawable = AppCompatResources.getDrawable(RTApplication.getContext(), R.drawable.ic_play);
                clearSeekBar();
                break;
            case PlaybackStateCompat.STATE_PAUSED:
                drawable = AppCompatResources.getDrawable(RTApplication.getContext(), R.drawable.ic_play);
                break;
            case PlaybackStateCompat.STATE_BUFFERING:
            case PlaybackStateCompat.STATE_PLAYING:
                drawable = AppCompatResources.getDrawable(RTApplication.getContext(), R.drawable.ic_pause);
                break;
            default:
        }

        playPauseImageView.setImageDrawable(drawable);
        adapter.updatePlayingRow();
        if (state.getErrorMessage() != null)
            Toast.makeText(this, state.getErrorMessage(), Toast.LENGTH_SHORT).show();
    }

    public void applyPreferences() {
        RTApplication.getPreferencesData().getAllPreferences();

        Utils.setImageBackground(this, this.findViewById(R.id.main));

        // обновление видимости панелей

        Toolbar toolbarLeft, toolbarRight, toolbarUp, toolbarDown;
        toolbarLeft = findViewById(R.id.toolbar_left);
        toolbarRight = findViewById(R.id.toolbar_right);
        toolbarUp = findViewById(R.id.toolbar_up);
        toolbarDown = findViewById(R.id.toolbar_down);

        try {
            switch (RTApplication.getPreferencesData().getToolbarPosition()) {
                case 1:
                    if (toolbarLeft.getVisibility() != View.VISIBLE)
                        toolbarLeft.setVisibility(View.VISIBLE);
                    if (toolbarRight.getVisibility() != View.GONE)
                        toolbarRight.setVisibility(View.GONE);
                    if (toolbarUp.getVisibility() != View.GONE)
                        toolbarUp.setVisibility(View.GONE);
                    if (toolbarDown.getVisibility() != View.GONE)
                        toolbarDown.setVisibility(View.GONE);
                    break;
                case 2:
                    if (toolbarLeft.getVisibility() != View.GONE)
                        toolbarLeft.setVisibility(View.GONE);
                    if (toolbarRight.getVisibility() != View.VISIBLE)
                        toolbarRight.setVisibility(View.VISIBLE);
                    if (toolbarUp.getVisibility() != View.GONE)
                        toolbarUp.setVisibility(View.GONE);
                    if (toolbarDown.getVisibility() != View.GONE)
                        toolbarDown.setVisibility(View.GONE);
                    break;
                case 3:
                    if (toolbarLeft.getVisibility() != View.GONE)
                        toolbarLeft.setVisibility(View.GONE);
                    if (toolbarRight.getVisibility() != View.GONE)
                        toolbarRight.setVisibility(View.GONE);
                    if (toolbarUp.getVisibility() != View.VISIBLE)
                        toolbarUp.setVisibility(View.VISIBLE);
                    if (toolbarDown.getVisibility() != View.GONE)
                        toolbarDown.setVisibility(View.GONE);
                    break;
                case 4:
                    if (toolbarLeft.getVisibility() != View.GONE)
                        toolbarLeft.setVisibility(View.GONE);
                    if (toolbarRight.getVisibility() != View.GONE)
                        toolbarRight.setVisibility(View.GONE);
                    if (toolbarUp.getVisibility() != View.GONE)
                        toolbarUp.setVisibility(View.GONE);
                    if (toolbarDown.getVisibility() != View.VISIBLE)
                        toolbarDown.setVisibility(View.VISIBLE);
                    break;
                default:
               }
            } catch (NumberFormatException e) {
                System.out.println("Invalid");
            }

        // обновление размеров шрифта
        if (filesRecyclerView.getAdapter() != null)
            filesRecyclerView.getAdapter().notifyDataSetChanged();

        Space topSpace, leftSpace, rightSpace, bottomSpace;

        topSpace = findViewById(R.id.top_space);
        leftSpace = findViewById(R.id.left_space);
        rightSpace = findViewById(R.id.right_space);
        bottomSpace = findViewById(R.id.bottom_space);

        ViewGroup.LayoutParams params = topSpace.getLayoutParams();
        params.height = RTApplication.getPreferencesData().getTopSpace();
        topSpace.setLayoutParams(params);

        params = leftSpace.getLayoutParams();
        params.width = RTApplication.ScreenAuto.INSETS_LEFT -
                RTApplication.ScreenAuto.PADDING_LEFT +
                RTApplication.getPreferencesData().getLeftSpace();
        leftSpace.setLayoutParams(params);

        params = rightSpace.getLayoutParams();
        params.width = RTApplication.getPreferencesData().getRightSpace();
        rightSpace.setLayoutParams(params);

        params = bottomSpace.getLayoutParams();
        params.height = RTApplication.getPreferencesData().getBottomSpace();
        bottomSpace.setLayoutParams(params);

        showShuffleIcon();
    }

    boolean firstStart = true;

    private void applyNoShowPreferences() {
        if (!firstStart || RTApplication.getPreferencesData().getPlayOnStartMode() == 0)
            return;

        String track = RTApplication.getPreferencesData().getLastPlayedFile();
        if (track.isEmpty())
            return;
        SoundSourceManager manager = RTApplication.getSoundSourceManager();
        if (manager.isFile(track)) {
            openFolder(manager.directory(FileUtils.extractFilePath(track)));
        } else {
            manager.createViewableFavoritesRadioStationsList();
            showRows(false);
        }
        serviceLink.play(track);
    }

    @NonNull
    private String timeFormat(long value) {
        long totalSeconds = value / 1000;
        long minutes = totalSeconds / 60;
        long seconds = totalSeconds % 60;
        return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds);
    }

    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            refreshProgress();
            ui.postDelayed(this, 500);
        }
    };

    private void refreshProgress() {
        if (!serviceLink.isMediaServiceReady() || seeking)
            return;
        int duration = (int) Math.min(Integer.MAX_VALUE, serviceLink.getDuration());
        int position = (int) Math.min(duration, serviceLink.getPosition());
        soundSeekBar.setMax(duration);
        soundSeekBar.setProgress(position);
        positionTextView.setText(timeFormat(position));
        durationSoundTextView.setText(timeFormat(duration));
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        IntentFilter volumes = new IntentFilter(Intent.ACTION_MEDIA_MOUNTED);
        volumes.addAction(Intent.ACTION_MEDIA_EJECT);
        volumes.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        volumes.addAction(Intent.ACTION_MEDIA_REMOVED);
        volumes.addAction(Intent.ACTION_MEDIA_BAD_REMOVAL);
        volumes.addDataScheme("file");
        ContextCompat.registerReceiver(this, mediaReceiver, volumes, ContextCompat.RECEIVER_EXPORTED);
        RTApplication.getSoundSourceManager().metadataExtractor.setListener(adapter::notifyByTrack);
        serviceLink.bindService();
    }

    @Override
    protected void onStop() {
        started = false;
        unregisterReceiver(mediaReceiver);
        RTApplication.getSoundSourceManager().metadataExtractor.setListener(null);
        cancelBrowserLoad();
        serviceLink.unbindService();
        RTApplication.getPreferencesData().putAllPreferences();
        super.onStop();
    }

    @Override
    public void onClick(View view) {
        int position = adapter.recyclerView.getChildAdapterPosition(view);
        List<SoundItem> rows = RTApplication.getSoundSourceManager().getViewableList();
        if (position < 0 || position >= rows.size())
            return;
        SoundItem item = rows.get(position);
        switch (item.state) {
            case fiFile:
                serviceLink.play(item.getFullName());
                break;
            case fiRadioStation:
            case fiRadioFavoriteStation:
                serviceLink.play(item.location);
                break;
            default:
                openFolder(item);
                break;
        }
    }

    private void showRoot() {
        cancelBrowserLoad();
        browserFolder = null;
        moreStations = false;
        RTApplication.getSoundSourceManager().createViewableRootList();
        showRows(false);
    }

    private void openFolder(SoundItem item) {
        switch (item.state) {
            case fiRadioParentDirectory:
                showRoot();
                break;
            case fiRadioFavorites:
                cancelBrowserLoad();
                browserFolder = item;
                moreStations = false;
                RTApplication.getSoundSourceManager().createViewableFavoritesRadioStationsList();
                showRows(false);
                break;
            default:
                loadFolder(item, 0);
                break;
        }
    }

    private void cancelBrowserLoad() {
        browserGeneration++;
        if (browserRequest != null) {
            browserRequest.cancel(true);
            browserRequest = null;
        }
        findViewById(R.id.browser_progress).setVisibility(View.GONE);
    }

    private void loadFolder(SoundItem item, int offset) {
        cancelBrowserLoad();
        int generation = browserGeneration;
        boolean radio = item.state == SoundItem.SourceItemType.fiRadioRoot
                || item.state == SoundItem.SourceItemType.fiRadioCountry
                || item.state == SoundItem.SourceItemType.fiRadioStationParentDirectory;
        SoundSourceManager manager = RTApplication.getSoundSourceManager();
        findViewById(R.id.browser_progress).setVisibility(View.VISIBLE);
        browserRequest = (radio ? manager.radioRequests : manager.fileRequests).submit(() -> {
            try {
                List<SoundItem> rows = radio ? manager.loadRadio(item, offset)
                        : manager.loadDirectory(item);
                ui.post(() -> {
                    if (!started || generation != browserGeneration)
                        return;
                    cancelBrowserLoad();
                    if (rows == null) {
                        showRoot();
                        return;
                    }
                    browserFolder = item;
                    int count = rows.size() - (offset == 0 ? 1 : 0);
                    stationOffset = offset + count;
                    moreStations = item.state == SoundItem.SourceItemType.fiRadioCountry
                            && count == SoundSourceInternetRadio.PAGE_SIZE;
                    manager.showItems(rows, offset > 0);
                    showRows(offset > 0);
                });
            } catch (RuntimeException error) {
                Log.w("RTPlayer", "Library lookup failed", error);
                ui.post(() -> {
                    if (!started || generation != browserGeneration)
                        return;
                    cancelBrowserLoad();
                    Toast.makeText(this, radio ? getString(R.string.radio_load_error)
                            : error.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void showRows(boolean append) {
        adapter.update(RTApplication.getSoundSourceManager().getViewableList());
        if (!append)
            filesRecyclerView.scrollToPosition(0);
    }

    private final RecyclerView.OnScrollListener scrollListener = new RecyclerView.OnScrollListener() {
        @Override
        public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
            if (dy > 0 && !recyclerView.canScrollVertically(1) && browserRequest == null
                    && moreStations && browserFolder != null) {
                loadFolder(browserFolder, stationOffset);
            }
        }
    };

/*    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int action = event.getAction();
        int keyCode = event.getKeyCode();

        if (action == KeyEvent.ACTION_DOWN) {
            Toast.makeText(getApplicationContext(), "код: " + Integer.toString(keyCode), Toast.LENGTH_SHORT).show();
        }

        switch (keyCode) {
            case KeyEvent.KEYCODE_VOLUME_UP:
                if (action == KeyEvent.ACTION_DOWN) {
                    RTApplication.mediaService.VolumeUp(1);
                }
                return true;
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                if (action == KeyEvent.ACTION_DOWN) {
                    RTApplication.mediaService.VolumeDown(1);
                }
                return true;
            default: {
                return super.dispatchKeyEvent(event);
            }
        }

    }*/

    public void showDeleteFileDialog(String filename) {
        DialogFragment dialog = DeleteFileDialog.newInstance(filename);
        dialog.show(getSupportFragmentManager(), "msg");
    }

    @Override
    public void onDialogButtonClickListener(int action, Object param) {
        String filename = "";
        if (param instanceof String)
            filename = (String)param;
        //Toast.makeText(getApplicationContext(), "Удаление " + filename, Toast.LENGTH_SHORT).show();
        RTApplication.getSoundSourceManager().removeItem(filename);
        adapter.update(RTApplication.getSoundSourceManager().getViewableList());

        if (filename.equals(serviceLink.getCurrentPlayedSound()))
            serviceLink.nextSound();
    }
}
