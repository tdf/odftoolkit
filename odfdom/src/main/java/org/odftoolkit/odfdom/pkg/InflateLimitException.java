/**
 * **********************************************************************
 *
 * <p>DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER
 *
 * <p>Copyright 2026 The Document Foundation.
 *
 * <p>Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of the License at
 * http://www.apache.org/licenses/LICENSE-2.0. You can also obtain a copy of the License at
 * http://odftoolkit.org/docs/license.txt
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied.
 *
 * <p>See the License for the specific language governing permissions and limitations under the
 * License.
 *
 * <p>**********************************************************************
 */
package org.odftoolkit.odfdom.pkg;

import java.io.IOException;

/**
 * Thrown when a package entry inflates past one of the limits that guard against "zip bombs". The
 * limits are set with system properties, in bytes where they are sizes, and read each time an entry
 * is opened:
 *
 * <ul>
 *   <li>{@code odfdom.zip.maxInflateRatio} (default 500): past the grace size, an entry may inflate
 *       to at most this many times the compressed bytes read for it; 0 or less turns it off. Not
 *       applied to uncompressed media that ODFDOM deflates itself (names ending in .bmp, .dib,
 *       .tif, .tiff or .wav, unless the manifest declares the entry as XML), because a
 *       single-colour image deflates about as far as any bomb can.
 *   <li>{@code odfdom.zip.inflateGraceSize} (default 16777216, 16 MB): how much an entry may
 *       inflate before the ratio is checked.
 *   <li>{@code odfdom.zip.maxEntrySize} (default 0, off): the most any entry, media included, may
 *       inflate to; 0 or less turns it off.
 * </ul>
 *
 * <p>Methods that cannot declare an {@link IOException}, such as {@link
 * OdfPackage#getBytes(String)} and {@link OdfPackage#getInputStream(String)}, throw it wrapped in a
 * {@link java.io.UncheckedIOException}.
 */
public class InflateLimitException extends IOException {
  private static final long serialVersionUID = 1L;

  InflateLimitException(String message) {
    super(message);
  }
}
