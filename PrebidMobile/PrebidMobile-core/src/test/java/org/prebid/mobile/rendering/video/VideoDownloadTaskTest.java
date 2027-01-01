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

import android.app.Activity;
import android.net.Uri;
import android.media.MediaMetadataRetriever;
import android.content.Context;
import okhttp3.HttpUrl;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mockito;
import org.prebid.mobile.configuration.AdUnitConfiguration;
import org.prebid.mobile.rendering.loading.FileDownloadListener;
import org.prebid.mobile.rendering.networking.BaseNetworkTask;
import org.prebid.mobile.test.utils.ResourceUtils;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.util.DataSource;
import org.robolectric.shadows.ShadowMediaMetadataRetriever;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.robolectric.annotation.LooperMode.Mode.LEGACY;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LEGACY)
public class VideoDownloadTaskTest {
    private BaseNetworkTask.GetUrlParams params;
    private MockWebServer server;
    private String path;
    private String error;
    private File file;
    private Context context;

    private FileDownloadListener listener = new FileDownloadListener() {
        @Override
        public void onFileDownloaded(String path) {
            VideoDownloadTaskTest.this.path = path;
        }

        @Override
        public void onFileDownloadError(String error) {
            VideoDownloadTaskTest.this.error = error;
        }
    };

    @Before
    public void setup() {
        file = new File("test");
        server = new MockWebServer();
        params = new BaseNetworkTask.GetUrlParams();
        path = null;
        error = null;
        params.name = BaseNetworkTask.DOWNLOAD_TASK;
        params.userAgent = "user-agent";
        HttpUrl baseUrl = server.url("/first");
        params.url = baseUrl.url().toString();
        params.requestType = "GET";
        context = Robolectric.buildActivity(Activity.class).create().get();
    }

    @After
    public void tearDown() throws IOException {
        server.shutdown();
        file.delete();
    }

    @Test
    public void testSuccessDoInBackground() throws IOException {
        String body = ResourceUtils.convertResourceToString("mraid.js");
        server.enqueue(new MockResponse().setResponseCode(200).setBody(body));

        VideoDownloadTask baseNetworkTask = new VideoDownloadTask(
                context.getApplicationContext(),
                file, listener, Mockito.mock(AdUnitConfiguration.class));

        baseNetworkTask.execute(params);

        assertNotNull(path);
    }

    @Test(expected = NullPointerException.class)
    public void testNullFile() {
        VideoDownloadTask task = new VideoDownloadTask(context.getApplicationContext(), null, listener, Mockito.mock(AdUnitConfiguration.class));
        task.execute(params);
    }

    @Test
    public void testWrongData() {
        server.enqueue(new MockResponse().setResponseCode(401).setBody("Not found"));
        VideoDownloadTask task = new VideoDownloadTask(context.getApplicationContext(), file, listener, Mockito.mock(AdUnitConfiguration.class));
        task.execute(params);
        assertNotNull(error);
    }

    @Test
    public void download_movesTheCompleteFileIntoPlace_andLeavesNoPartialFile() throws IOException {
        String body = ResourceUtils.convertResourceToString("mraid.js");
        server.enqueue(new MockResponse().setResponseCode(200).setBody(body));

        VideoDownloadTask task = new VideoDownloadTask(
                context.getApplicationContext(),
                file, listener, Mockito.mock(AdUnitConfiguration.class));
        task.execute(params);

        assertNotNull(path);
        assertEquals(body.length(), file.length());
        File dir = file.getAbsoluteFile().getParentFile();
        String[] partials = dir.list((d, name) -> name.startsWith(file.getName() + ".") && name.endsWith(".part"));
        assertEquals(0, partials == null ? 0 : partials.length);
    }

    @Test
    public void anAudioFileOnDisk_isKept() throws IOException {
        assertEquals("on disk", contentAfterLoadingAgain(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));
        assertEquals(0, server.getRequestCount());
    }

    @Test
    public void aVideoFileOnDisk_isKept() throws IOException {
        assertEquals("on disk", contentAfterLoadingAgain(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO));
        assertEquals(0, server.getRequestCount());
    }

    @Test
    public void aFileWithNoMediaInIt_isDownloadedAgain() throws IOException {
        assertEquals("downloaded", contentAfterLoadingAgain(MediaMetadataRetriever.METADATA_KEY_TITLE));
    }

    @Test
    public void mediaWithTheSameFileName_isEachAdsOwn() throws IOException {
        assertEquals("ad a", downloaded("/a/audio.mp3", "ad a"));
        // Ad A's file is whole and fresh: under a shared name, ad B would play it.
        assertEquals("ad b", downloaded("/b/audio.mp3", "ad b"));
        assertEquals("ad a", read(mediaFile("/a/audio.mp3")));
        assertEquals(2, server.getRequestCount());
    }

    /** What is stored for the media at {@code urlPath} once an ad has loaded it. */
    private String downloaded(String urlPath, String body) throws IOException {
        server.enqueue(new MockResponse().setResponseCode(200).setBody(body));
        File media = mediaFile(urlPath);
        params.url = server.url(urlPath).toString();

        new VideoDownloadTask(
                context.getApplicationContext(),
                media, listener, Mockito.mock(AdUnitConfiguration.class)).execute(params);

        ShadowMediaMetadataRetriever.addMetadata(
                DataSource.toDataSource(context, Uri.fromFile(media)),
                MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO, "yes");
        return read(media);
    }

    private File mediaFile(String urlPath) {
        return new File(context.getFilesDir(), LruController.getShortenedPath(server.url(urlPath).toString()));
    }

    private static String read(File media) throws IOException {
        return new String(Files.readAllBytes(media.toPath()));
    }

    /** What the file holds after another ad loads the same media; {@code key} is what it has of its own. */
    private String contentAfterLoadingAgain(int key) throws IOException {
        file = new File("media-with-" + key);
        Files.write(file.toPath(), "on disk".getBytes());
        ShadowMediaMetadataRetriever.addMetadata(
                DataSource.toDataSource(context, Uri.fromFile(file)), key, "yes");
        server.enqueue(new MockResponse().setResponseCode(200).setBody("downloaded"));

        new VideoDownloadTask(
                context.getApplicationContext(),
                file, listener, Mockito.mock(AdUnitConfiguration.class)).execute(params);

        assertNotNull(path);
        return new String(Files.readAllBytes(file.toPath()));
    }
}
