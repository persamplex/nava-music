package ir.nava.music;

import android.media.MediaPlayer;

/**
 * Keep the newest user-selected position visible until MediaPlayer actually
 * completes its seek. Only one seek is issued at a time; rapid gestures
 * replace the waiting target, preventing an older callback from releasing it.
 * All audio position/statistics reads remain separate from this UI hold.
 */
public final class NavaSeekGuard implements MediaPlayer.OnSeekCompleteListener {
    private static final NavaSeekGuard INSTANCE = new NavaSeekGuard();
    private MediaPlayer owner;
    private int active = -1;
    private int latest = -1;

    private NavaSeekGuard() {}

    public static void request(MediaPlayer player, int ms) {
        INSTANCE.requestInternal(player, Math.max(0, ms));
    }

    /** -1 means present the player's actual position, including a valid 0ms. */
    public static int pending(MediaPlayer player) {
        return INSTANCE.pendingInternal(player);
    }

    public static void clear() {
        INSTANCE.clearInternal();
    }

    private synchronized int pendingInternal(MediaPlayer player) {
        return player != null && player == owner ? latest : -1;
    }

    private synchronized void clearInternal() {
        owner = null;
        active = -1;
        latest = -1;
    }

    private synchronized void requestInternal(MediaPlayer player, int target) {
        if (player == null) return;
        if (owner == player && active >= 0) {
            latest = target;
            return;
        }
        owner = player;
        latest = target;
        begin(player,target);
    }

    private void begin(MediaPlayer player,int target) {
        // Set the request before calling the async API: even an immediate
        // callback is safe. The current app has no other seek listener.
        active = target;
        try {
            player.setOnSeekCompleteListener(this);
            player.seekTo(target);
        } catch (RuntimeException ex) {
            clearInternal();
        }
    }

    @Override public synchronized void onSeekComplete(MediaPlayer player) {
        // A released player's late event must not affect the replacement track.
        if (player != owner || active < 0) return;
        if (latest != active) {
            // A later gesture superseded this actual seek; keep its UI held and
            // issue exactly the newest target, not every intermediate request.
            begin(player,latest);
        } else {
            clearInternal();
        }
    }
}
