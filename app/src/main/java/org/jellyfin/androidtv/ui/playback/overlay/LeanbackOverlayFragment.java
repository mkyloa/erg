package org.jellyfin.androidtv.ui.playback.overlay;

import static org.koin.java.KoinJavaComponent.inject;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.leanback.app.PlaybackSupportFragment;
import androidx.leanback.widget.PlaybackSeekDataProvider;
import androidx.leanback.widget.PlaybackSeekUi;

import org.jellyfin.androidtv.preference.UserPreferences;
import org.jellyfin.androidtv.preference.UserSettingPreferences;
import org.jellyfin.androidtv.ui.playback.CustomPlaybackOverlayFragment;
import org.jellyfin.androidtv.ui.playback.PlaybackController;
import org.jellyfin.androidtv.ui.playback.PlaybackControllerContainer;
import org.jellyfin.sdk.api.client.ApiClient;

import coil3.ImageLoader;
import kotlin.Lazy;
import timber.log.Timber;

public class LeanbackOverlayFragment extends PlaybackSupportFragment {
    /** Erg: playback continues from the scrubbed position this long after a tap, in case more follow. */
    private static final long SCRUB_COMMIT_DELAY_MS = 550;
    /** Erg: letting go of a held key says "here" more clearly than a tap does, so that waits less. */
    private static final long SCRUB_RELEASE_COMMIT_DELAY_MS = 400;
    /** Erg: a held key continues when it's let go. This only covers a key-up that never arrives. */
    private static final long SCRUB_HELD_COMMIT_DELAY_MS = 1500;

    private CustomPlaybackTransportControlGlue playerGlue;
    private VideoPlayerAdapter playerAdapter;
    private boolean shouldShowOverlay = true;
    private boolean scrubbing = false;
    private boolean hideAfterScrub = false;
    private boolean pausedBeforeScrub = false;
    private long scrubPosition = 0;
    private long scrubStepMs = 0;
    private boolean scrubKeyDown = false;
    private boolean scrubKeyHeld = false;
    private long scrubKeyEventTime = 0;
    @Nullable
    private ScrubAcceleration scrubAcceleration;
    @Nullable
    private SeekBarMotion seekBarMotion;
    @Nullable
    private CustomSeekProvider seekProvider;
    private final Handler scrubHandler = new Handler(Looper.getMainLooper());
    private final Runnable commitScrub = this::commitScrub;
    private Lazy<PlaybackControllerContainer> playbackControllerContainer = inject(PlaybackControllerContainer.class);
    private final Lazy<UserSettingPreferences> userSettingPreferences = inject(UserSettingPreferences.class);
    private Lazy<ImageLoader> imageLoader = inject(ImageLoader.class);
    private Lazy<ApiClient> api = inject(ApiClient.class);
    private Lazy<UserPreferences> userPreferences = inject(UserPreferences.class);

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setBackgroundType(BG_LIGHT);

        PlaybackController playbackController = playbackControllerContainer.getValue().getPlaybackController();
        if (playbackController == null) {
            Timber.w("PlaybackController is null, skipping initialization.");
            return;
        }

        playerAdapter = new VideoPlayerAdapter(playbackController, this);
        playerGlue = new CustomPlaybackTransportControlGlue(getContext(), playerAdapter, playbackController);
        playerGlue.setHost(new CustomPlaybackFragmentGlueHost(this));
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        super.hideControlsOverlay(false);
    }

    public void initFromView(CustomPlaybackOverlayFragment customPlaybackOverlayFragment) {
        playerGlue.setInitialPlaybackDrawable();
        playerAdapter.setMasterOverlayFragment(customPlaybackOverlayFragment);
    }

    @Override
    public void showControlsOverlay(boolean runAnimation) {
        if (shouldShowOverlay) {
            super.showControlsOverlay(runAnimation);
            playerAdapter.getMasterOverlayFragment().show();
        }
    }

    @Override
    public void hideControlsOverlay(boolean runAnimation) {
        super.hideControlsOverlay(runAnimation);
        playerAdapter.getMasterOverlayFragment().hide();
    }

    /**
     * Erg: wraps leanback's seek client so scrubbing ends by itself. Leanback pauses and waits for
     * OK; here playback also continues once the seek bar hasn't moved for a moment.
     */
    @Override
    public void setPlaybackSeekUiClient(@Nullable PlaybackSeekUi.Client client) {
        super.setPlaybackSeekUiClient(client == null ? null : new PlaybackSeekUi.Client() {
            @Override
            public boolean isSeekEnabled() {
                return client.isSeekEnabled();
            }

            @Override
            public PlaybackSeekDataProvider getPlaybackSeekDataProvider() {
                return client.getPlaybackSeekDataProvider();
            }

            @Override
            public void onSeekStarted() {
                // The seek bar can lag behind the player, which would swallow part of the first step
                playerAdapter.updateCurrentPosition();
                scrubbing = true;
                pausedBeforeScrub = isPlaybackPaused();
                scrubPosition = playerAdapter.getCurrentPosition();
                scrubAcceleration = new ScrubAcceleration(scrubStepMs, playerAdapter.getDuration());
                client.onSeekStarted();
                setFading(false);

                SeekBarMotion motion = getSeekBarMotion();
                if (motion != null) {
                    motion.start();
                    if (scrubKeyDown) motion.grab();
                }
            }

            @Override
            public void onSeekPositionChanged(long pos) {
                client.onSeekPositionChanged(pos);
                scrubPosition = pos;
                if (seekBarMotion != null) seekBarMotion.moved();
                scheduleScrubCommit(scrubKeyDown ? SCRUB_HELD_COMMIT_DELAY_MS : SCRUB_COMMIT_DELAY_MS);
            }

            @Override
            public void onSeekFinished(boolean cancelled) {
                scrubHandler.removeCallbacks(commitScrub);
                scrubbing = false;
                scrubAcceleration = null;
                // Before the bar goes back to showing the player's position
                if (seekBarMotion != null) seekBarMotion.finish();
                client.onSeekFinished(cancelled);
                // Leanback takes a video that is still loading for a paused one and wouldn't resume it
                if (cancelled && !pausedBeforeScrub && isPlaybackPaused()) playerAdapter.play();
                // Back puts the seek bar where the video is right away, not at the next progress update
                if (cancelled) playerAdapter.updateCurrentPosition();
                // When playback resumes, setControlsOverlayAutoHideEnabled hides the controls instead
                if (cancelled && pausedBeforeScrub) scrubHandler.post(LeanbackOverlayFragment.this::hideAfterScrub);
            }
        });
    }

    /** Erg: true while the seek bar is being moved and playback hasn't jumped there yet. */
    public boolean isScrubbing() {
        return scrubbing;
    }

    /**
     * Erg: starts scrubbing with a left/right press made while the controls are hidden.
     *
     * @return false when the current media can't be scrubbed
     */
    public boolean startScrubbing(@NonNull KeyEvent event) {
        View seekBar = getSeekBar();
        if (seekBar == null) return false;

        hideAfterScrub = true;
        seekBar.requestFocus();
        seekBar.dispatchKeyEvent(event);
        if (!scrubbing) hideAfterScrub = false;
        return scrubbing;
    }

    /**
     * Erg: sees each left/right key event before the seek bar does. A held key picks up speed: the
     * seek bar moves one step per event by itself, so the steps beyond that are added here first.
     */
    public void onDirectionKey(@NonNull KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_UP) {
            // Comes by more than once when the event isn't consumed further down
            if (!scrubKeyDown) return;
            boolean held = scrubKeyHeld;
            scrubKeyDown = false;
            scrubKeyHeld = false;
            if (!scrubbing) return;

            if (seekBarMotion != null) seekBarMotion.release();
            scheduleScrubCommit(held ? SCRUB_RELEASE_COMMIT_DELAY_MS : SCRUB_COMMIT_DELAY_MS);
            return;
        }
        if (event.getAction() != KeyEvent.ACTION_DOWN) return;

        long sinceLastEvent = event.getEventTime() - scrubKeyEventTime;
        scrubKeyEventTime = event.getEventTime();
        scrubKeyDown = true;

        if (event.getRepeatCount() == 0) {
            scrubKeyHeld = false;
            if (scrubAcceleration != null) scrubAcceleration.reset();
            if (scrubbing && seekBarMotion != null) seekBarMotion.grab();
            return;
        }
        scrubKeyHeld = true;
        if (!scrubbing || scrubAcceleration == null || playerGlue.getControlsRow() == null) return;

        int steps = scrubAcceleration.stepsFor(event.getEventTime() - event.getDownTime(), sinceLastEvent);
        if (steps <= 1) return;

        long distance = (steps - 1) * scrubStepMs;
        boolean forward = event.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT;
        long position = Math.max(0, Math.min(playerAdapter.getDuration(), scrubPosition + (forward ? distance : -distance)));
        // Where the seek bar takes its own step from
        playerGlue.getControlsRow().setCurrentPosition(position);
    }

    private void scheduleScrubCommit(long delay) {
        scrubHandler.removeCallbacks(commitScrub);
        scrubHandler.postDelayed(commitScrub, delay);
    }

    @Nullable
    @SuppressLint("RestrictedApi")
    private SeekBarMotion getSeekBarMotion() {
        View seekBar = getSeekBar();
        if (!(seekBar instanceof androidx.leanback.widget.SeekBar)) return null;
        if (seekBarMotion == null || seekBarMotion.getBar() != seekBar) {
            if (seekBarMotion != null) seekBarMotion.finish();
            seekBarMotion = new SeekBarMotion((androidx.leanback.widget.SeekBar) seekBar);
        }
        return seekBarMotion;
    }

    /** Erg: true when the user paused, which moving the seek bar doesn't count as. */
    public boolean isPausedByUser() {
        return scrubbing ? pausedBeforeScrub : isPlaybackPaused();
    }

    private boolean isPlaybackPaused() {
        PlaybackController playbackController = playbackControllerContainer.getValue().getPlaybackController();
        return playbackController != null && playbackController.isPaused();
    }

    /** Erg: leaves the controls as they were when scrubbing started with them hidden. */
    private void hideAfterScrub() {
        if (!hideAfterScrub || scrubbing) return;
        hideAfterScrub = false;
        hideOverlay();
    }

    @Override
    public void setControlsOverlayAutoHideEnabled(boolean enabled) {
        super.setControlsOverlayAutoHideEnabled(enabled);
        // Leanback shows the controls whenever playback resumes, and once more right after a cancelled
        // scrub, hence the post
        if (enabled) scrubHandler.post(this::hideAfterScrub);
    }

    private void commitScrub() {
        View seekBar = getSeekBar();
        // The seek bar confirms the position when OK is released
        if (scrubbing && seekBar != null) seekBar.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER));
    }

    @Nullable
    private View getSeekBar() {
        View view = getView();
        return view == null ? null : view.findViewById(androidx.leanback.R.id.playback_progress);
    }

    @Override
    public void onDestroyView() {
        scrubHandler.removeCallbacksAndMessages(null);
        if (seekBarMotion != null) seekBarMotion.finish();
        seekBarMotion = null;
        super.onDestroyView();
    }

    public void updateCurrentPosition() {
        playerAdapter.updateCurrentPosition();
        updatePlayState();
        if (seekProvider != null) seekProvider.keepWarm(playerAdapter.getCurrentPosition());
    }

    public void updatePlayState() {
        playerAdapter.updatePlayState();
        playerGlue.updatePlayState();
    }

    public void setShouldShowOverlay(boolean shouldShowOverlay) {
        this.shouldShowOverlay = shouldShowOverlay;
    }

    public void hideOverlay() {
        hideControlsOverlay(true);
    }

    public void setFading(boolean fadingEnabled) {
        playerAdapter.getMasterOverlayFragment().setFadingEnabled(fadingEnabled);
    }

    public void mediaInfoChanged() {
        org.jellyfin.sdk.model.api.BaseItemDto currentlyPlayingItem = playbackControllerContainer.getValue().getPlaybackController().getCurrentlyPlayingItem();
        if (currentlyPlayingItem == null) return;

        playerGlue.invalidatePlaybackControls();
        playerGlue.setSeekEnabled(playerAdapter.canSeek());

        long skipForwardLength = userSettingPreferences.getValue().get(UserSettingPreferences.Companion.getSkipForwardLength()).longValue();
        scrubStepMs = skipForwardLength;
        seekProvider = playerAdapter.canSeek() ? new CustomSeekProvider(playerAdapter, imageLoader.getValue(), api.getValue(), requireContext(), skipForwardLength) : null;
        playerGlue.setSeekProvider(seekProvider);
        recordingStateChanged();
        playerAdapter.updateDuration();
    }

    public void recordingStateChanged() {
        playerGlue.recordingStateChanged();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (playerAdapter != null) {
            playerAdapter.getMasterOverlayFragment().onPause();
        }
    }

    public CustomPlaybackTransportControlGlue getPlayerGlue() {
        return playerGlue;
    }

    public void onFullyInitialized() {
        updatePlayState();
        playerGlue.addMediaActions();
    }
}
