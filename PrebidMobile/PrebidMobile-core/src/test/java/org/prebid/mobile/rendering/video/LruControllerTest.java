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

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 19)
public class LruControllerTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void aMediaUrl_alwaysHasTheSamePath() {
        String path = LruController.getShortenedPath("https://cdn/a/file.mp4");

        assertEquals(path, LruController.getShortenedPath("https://cdn/a/file.mp4"));
        assertEquals(0, path.lastIndexOf('/'));
    }

    @Test
    public void filesWithTheSameName_haveTheirOwnPaths() {
        String path = LruController.getShortenedPath("https://cdn/a/file.mp4");

        assertNotEquals(path, LruController.getShortenedPath("https://cdn/b/file.mp4"));
        assertNotEquals(path, LruController.getShortenedPath("https://cdn/a/file.mp3"));
        assertNotEquals(path, LruController.getShortenedPath("https://cdn/a/file.mp4?id=2"));
    }

    @Test
    public void onlyOldMediaIsDeleted() throws IOException {
        File recent = aged(LruController.getShortenedPath("https://cdn/a/file.mp4"), 119);
        File old = aged(LruController.getShortenedPath("https://cdn/b/file.mp4"), 121);
        File oldPartial = aged(old.getName() + ".1.part", 121);
        File notMedia = aged("host-app-file", 121);

        LruController.deleteOldMedia(folder.getRoot());

        assertTrue(recent.exists());
        assertFalse(old.exists());
        assertFalse(oldPartial.exists());
        assertTrue(notMedia.exists());
    }

    @Test
    public void noDirectory_nothingToDelete() {
        LruController.deleteOldMedia(null);
        LruController.deleteOldMedia(new File(folder.getRoot(), "missing"));
    }

    private File aged(String name, int minutes) throws IOException {
        File file = new File(folder.getRoot(), name);
        assertTrue(file.createNewFile());
        assertTrue(file.setLastModified(System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(minutes)));
        return file;
    }
}
