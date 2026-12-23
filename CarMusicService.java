package br.com.painel;

import android.media.MediaDescription;
import android.media.browse.MediaBrowser.MediaItem;
import android.os.Bundle;
import android.service.media.MediaBrowserService;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Mostra as musicas do aparelho no Android Auto. */
public class CarMusicService extends MediaBrowserService {
    private static final int MAX = 500; // limite para nao estourar a comunicacao com o carro
    private Player player;

    @Override
    public void onCreate() {
        super.onCreate();
        player = Player.get(this);
        if (player.token() != null) setSessionToken(player.token());
    }

    @Override
    public BrowserRoot onGetRoot(String pkg, int uid, Bundle hints) {
        return new BrowserRoot("root", null);
    }

    @Override
    public void onLoadChildren(final String id, final Result<List<MediaItem>> result) {
        if (!player.library.isEmpty()) {
            result.sendResult(children(id));
            return;
        }
        result.detach();
        MusicLib.load(getApplicationContext(), new MusicLib.Callback() {
            @Override
            public void onLoaded(List<Track> tracks) {
                player.setLibrary(tracks);
                result.sendResult(children(id));
            }
        });
    }

    private List<MediaItem> children(String id) {
        List<MediaItem> out = new ArrayList<MediaItem>();
        if (id.equals("root")) {
            out.add(folder("all", "Todas as m\u00fasicas"));
            out.add(folder("folders", "Pastas"));
            out.add(folder("artists", "Artistas"));
        } else if (id.equals("folders") || id.equals("artists")) {
            boolean f = id.equals("folders");
            LinkedHashSet<String> names = new LinkedHashSet<String>();
            for (Track t : player.library) names.add(f ? t.folder : t.artist);
            for (String n : names) {
                if (out.size() >= MAX) break;
                out.add(folder((f ? "f:" : "a:") + n, n));
            }
        } else {
            for (Track t : Player.filter(player.library, id)) {
                if (out.size() >= MAX) break;
                out.add(new MediaItem(new MediaDescription.Builder()
                        .setMediaId(id + "\n" + t.uri).setTitle(t.title).setSubtitle(t.artist)
                        .build(), MediaItem.FLAG_PLAYABLE));
            }
        }
        return out;
    }

    private MediaItem folder(String id, String title) {
        return new MediaItem(new MediaDescription.Builder().setMediaId(id).setTitle(title).build(),
                MediaItem.FLAG_BROWSABLE);
    }
}
