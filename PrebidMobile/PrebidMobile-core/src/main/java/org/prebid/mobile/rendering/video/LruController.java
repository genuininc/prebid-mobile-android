/*
 *    Copyright 2018-2021 Prebid.org, Inc.
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 */

package org.prebid.mobile.rendering.video;

import android.content.Context;
import android.util.LruCache;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import org.prebid.mobile.LogUtil;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class LruController {
    private final static String TAG = LruController.class.getSimpleName();

    private final static String CACHE_POSTFIX = "_cache";

    /** Starts the name of every stored media file, and of no other file in the app's own directory. */
    private final static String MEDIA_PREFIX = "prebid-media-";

    /**
     * Media is reused for an hour after its download; an ad that took it at the end of that hour has
     * another one to play it in.
     */
    private static final long MAX_MEDIA_AGE_MS = TimeUnit.HOURS.toMillis(2);

    private static final int MAX_VIDEO_ENTRIES = 30;
    private final static LruCache<String, byte[]> lruCache = new LruCache<>(MAX_VIDEO_ENTRIES);

    public static void putVideoCache(String videoPath, byte[] data) {
        if (getVideoCache(videoPath) == null) {
            lruCache.put(videoPath, data);
        }
    }

    public static byte[] getVideoCache(String videoPath) {
        return lruCache.get(videoPath);
    }

    public static boolean isAlreadyCached(String videoPath) {
        return lruCache.get(videoPath) != null;
    }

    public static boolean saveCacheToFile(
        @NonNull
            Context context,
        @NonNull
            String videoPath) {

        File file = new File(context.getFilesDir(), videoPath);
        if (!file.exists() && getVideoCache(videoPath) != null) {
            try {
                byte[] data = getVideoCache(videoPath);
                OutputStream os = new FileOutputStream(file);
                os.write(data);
                os.close();
                lruCache.remove(videoPath);
                LogUtil.debug(TAG, "Cache saved to file");
                return true;
            }

            catch (Exception e) {
                LogUtil.error(TAG, "Failed to save cache to file: " + e.getMessage());
            }
        }
        return false;
    }

    /**
     * Where the media of {@code url} is stored, relative to the files directory. The name depends on
     * the whole URL: ad servers give different media the same file name ({@code /a/file.mp4} and
     * {@code /b/file.mp4}), and an ad must never play another one's.
     */
    public static String getShortenedPath(String url) {
        return "/" + MEDIA_PREFIX + UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Deletes the media in {@code directory} that no ad will play any more. An ad server that signs
     * its URLs gives the same media a new one on every request, so these would pile up.
     */
    public static void deleteOldMedia(@Nullable File directory) {
        File[] media = directory == null
            ? null
            : directory.listFiles((dir, name) -> name.startsWith(MEDIA_PREFIX));
        if (media == null) {
            return;
        }
        long oldest = System.currentTimeMillis() - MAX_MEDIA_AGE_MS;
        for (File file : media) {
            if (file.lastModified() < oldest && !file.delete()) {
                LogUtil.debug(TAG, "Could not delete old media: " + file.getName());
            }
        }
    }
}
