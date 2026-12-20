/**
 * **********************************************************************
 *
 * <p>DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER
 *
 * <p>Copyright 2008, 2010 Oracle and/or its affiliates. All rights reserved.
 *
 * <p>Use is subject to license terms.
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

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.utils.InputStreamStatistics;
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

class ZipHelper {

  /**
   * Past {@link #DEFAULT_INFLATE_GRACE_SIZE} bytes, an entry may inflate to at most this many times
   * the compressed bytes read for it. LibreOffice writes content.xml at up to about 250:1 for very
   * repetitive sheets, while deflate itself tops out near 1032:1. Uncompressed media that ODFDOM
   * deflates itself (BMP, TIFF, WAV) is not checked, see {@link #isRatioChecked}: a single-colour
   * BMP deflates to about 1030:1, as far as any bomb can, so no ratio tells the two apart. Such
   * entries are only limited by {@value #PROPERTY_MAX_ENTRY_SIZE}, which is off by default.
   * Override with the system property {@value #PROPERTY_MAX_INFLATE_RATIO}; 0 or less turns the
   * check off.
   */
  static final long DEFAULT_MAX_INFLATE_RATIO = 500L;

  /**
   * Bytes an entry may always inflate to before the ratio is checked. Override with the system
   * property {@value #PROPERTY_INFLATE_GRACE_SIZE}.
   */
  static final long DEFAULT_INFLATE_GRACE_SIZE = 16L * 1024L * 1024L;

  /**
   * Total bytes an entry may inflate to. Off (0) by default, as a sensible cap depends on the heap
   * the application has. Override with the system property {@value #PROPERTY_MAX_ENTRY_SIZE}; 0 or
   * less turns the check off.
   */
  static final long DEFAULT_MAX_ENTRY_SIZE = 0L;

  static final String PROPERTY_MAX_INFLATE_RATIO = "odfdom.zip.maxInflateRatio";
  static final String PROPERTY_INFLATE_GRACE_SIZE = "odfdom.zip.inflateGraceSize";
  static final String PROPERTY_MAX_ENTRY_SIZE = "odfdom.zip.maxEntrySize";

  private ZipFile mZipFile = null;
  private byte[] mZipBuffer = null;
  private OdfPackage mPackage = null;

  public ZipHelper(OdfPackage pkg, ZipFile zipFile) {
    mZipFile = zipFile;
    mZipBuffer = null;
    mPackage = pkg;
  }

  public ZipHelper(OdfPackage pkg, byte[] buffer) throws IOException {
    mZipBuffer = buffer;
    SeekableInMemoryByteChannel c = new SeekableInMemoryByteChannel(mZipBuffer);
    mZipFile =
        new ZipFile.Builder().setSeekableByteChannel(c).setUseUnicodeExtraFields(false).get();
    mPackage = pkg;
  }

  String entriesToMap(Map<String, ZipArchiveEntry> zipEntries) throws IOException, SAXException {
    String firstEntryName = null;
    if (mZipFile != null) {
      Enumeration<? extends ZipArchiveEntry> entries = mZipFile.getEntries();
      if (entries.hasMoreElements()) {
        ZipArchiveEntry zipEntry = entries.nextElement();
        if (zipEntry != null) {
          firstEntryName = zipEntry.getName();
          addZipEntry(zipEntry, zipEntries);
          while (entries.hasMoreElements()) {
            zipEntry = entries.nextElement();
            addZipEntry(zipEntry, zipEntries);
          }
        }
      }
    }
    return firstEntryName;
  }

  private boolean isValidZipEntryFileName(final String filePath) {
    if (filePath.length() == 0) {
      return false;
    }
    if (1 < filePath.length() && filePath.charAt(1) == ':') {
      return false;
    }
    int dots = 0;
    for (int i = 0; i < filePath.length(); ++i) {
      final char c = filePath.charAt(i);
      switch (c) {
        case '\\':
          return false;
        case '.':
          if (dots != -1) {
            ++dots;
          }
          break;
        case '/':
          if (dots == 1 || dots == 2 || i == 0) {
            return false;
          }
          dots = 0;
          break;
        default:
          dots = -1;
          if (c < 32 || (0xD800 <= c && c <= 0xDFFFF)) {
            return false;
          }
      }
    }
    return dots != 1 && dots != 2;
  }

  private void addZipEntry(ZipArchiveEntry zipEntry, Map<String, ZipArchiveEntry> zipEntries)
      throws SAXException {
    String filePath = zipEntry.getName();
    ErrorHandler errorHandler = mPackage.getErrorHandler();
    int zipMethod = zipEntry.getMethod();
    if (zipMethod != ZipArchiveEntry.STORED && zipMethod != ZipArchiveEntry.DEFLATED) {
      if (errorHandler != null) {
        errorHandler.error(
            new OdfValidationException(
                OdfPackageConstraint.PACKAGE_ENTRY_USING_INVALID_COMPRESSION,
                mPackage.getBaseURI(),
                filePath));
      }
    }
    if (!isValidZipEntryFileName(filePath)) {
      SAXParseException e =
          new OdfValidationException(
              OdfPackageConstraint.PACKAGE_ENTRY_INVALID_FILE_NAME,
              mPackage.getBaseURI(),
              filePath);
      if (errorHandler != null) {
        errorHandler.fatalError(e);
      }
      throw e;
    }
    if (zipEntries.containsKey(filePath)) {
      SAXParseException e =
          new OdfValidationException(
              OdfPackageConstraint.PACKAGE_ENTRY_DUPLICATE, mPackage.getBaseURI(), filePath);
      if (errorHandler != null) {
        errorHandler.fatalError(e);
      }
      throw e;
    }
    zipEntries.put(filePath, zipEntry);
  }

  InputStream getInputStream(ZipArchiveEntry entry) throws IOException {
    if (mZipFile != null) {
      InputStream in = mZipFile.getInputStream(entry);
      if (in == null) {
        return null;
      }
      String name = entry.getName();
      return new InflateLimitInputStream(
          in,
          name,
          entry.getCompressedSize(),
          isRatioChecked(name, manifestMediaType(name))
              ? Long.getLong(PROPERTY_MAX_INFLATE_RATIO, DEFAULT_MAX_INFLATE_RATIO)
              : 0L,
          Long.getLong(PROPERTY_MAX_ENTRY_SIZE, DEFAULT_MAX_ENTRY_SIZE),
          Long.getLong(PROPERTY_INFLATE_GRACE_SIZE, DEFAULT_INFLATE_GRACE_SIZE));
    } else {
      return null;
    }
  }

  /**
   * The media type the package manifest gives an entry, looked up as getManifestRDFMetadata does
   * (falling back to a directory entry of the same name), or null if it has none (yet).
   */
  private String manifestMediaType(String name) {
    if (mPackage == null || mPackage.getManifestEntries() == null) {
      return null;
    }
    return mPackage.getMediaTypeString(name);
  }

  /** Extensions of uncompressed media that ODFDOM deflates itself when it saves a package. */
  private static final Set<String> RAW_MEDIA_EXTENSIONS =
      Set.of("bmp", "dib", "tif", "tiff", "wav");

  /**
   * Whether the inflate ratio is checked for an entry: true unless the name has the extension of
   * uncompressed media (BMP, TIFF, WAV) and the manifest does not call the entry XML. The media
   * type matters because getManifestRDFMetadata parses any entry declared application/rdf+xml,
   * whatever its name.
   */
  static boolean isRatioChecked(String name, String mediaType) {
    if (mediaType != null && mediaType.toLowerCase(Locale.ROOT).contains("xml")) {
      return true;
    }
    int dot = name.lastIndexOf('.');
    return dot < 0
        || !RAW_MEDIA_EXTENSIONS.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
  }

  void close() throws IOException {
    if (mZipFile != null) {
      mZipFile.close();
      mZipFile = null;
    }
    mZipBuffer = null;
  }

  /**
   * Guards against "zip bombs": fails with an {@link InflateLimitException} once an entry inflates
   * past maxRatio times its compressed size (after graceSize bytes), or past maxSize bytes in
   * total. A limit of 0 or less turns that check off. The compressed size is the number of bytes
   * actually read from the archive when the wrapped stream reports it (commons-compress streams
   * do), so a forged compressed size in the entry's header does not widen the limit.
   */
  static final class InflateLimitInputStream extends FilterInputStream {
    private final String mName;
    private final long mHeaderCompressedSize;
    private final long mMaxRatio;
    private final long mMaxSize;
    private final long mGraceSize;
    private long mRead = 0;

    InflateLimitInputStream(
        InputStream in,
        String name,
        long headerCompressedSize,
        long maxRatio,
        long maxSize,
        long graceSize) {
      super(in);
      mName = name;
      mHeaderCompressedSize = headerCompressedSize;
      mMaxRatio = maxRatio;
      mMaxSize = maxSize;
      mGraceSize = graceSize;
    }

    private long compressedSize() {
      if (in instanceof InputStreamStatistics) {
        return ((InputStreamStatistics) in).getCompressedCount();
      }
      return mHeaderCompressedSize;
    }

    private void count(long n) throws IOException {
      if (n <= 0) {
        return;
      }
      mRead += n;
      if (mMaxSize > 0 && mRead > mMaxSize) {
        throw new InflateLimitException(
            "ZIP entry '"
                + mName
                + "' inflates to more than "
                + mMaxSize
                + " bytes; see the system property "
                + PROPERTY_MAX_ENTRY_SIZE);
      }
      if (mMaxRatio > 0 && mRead > mGraceSize) {
        long compressed = compressedSize();
        // same as mRead > mMaxRatio * compressed, without overflow
        if (compressed >= 0 && (mRead - 1) / mMaxRatio >= compressed) {
          throw new InflateLimitException(
              "ZIP entry '"
                  + mName
                  + "' inflates to more than "
                  + mMaxRatio
                  + " times its compressed size; see the system property "
                  + PROPERTY_MAX_INFLATE_RATIO);
        }
      }
    }

    @Override
    public int read() throws IOException {
      int b = super.read();
      if (b >= 0) {
        count(1);
      }
      return b;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
      int n = super.read(b, off, len);
      count(n);
      return n;
    }

    @Override
    public long skip(long n) throws IOException {
      long skipped = super.skip(n);
      count(skipped);
      return skipped;
    }
  }
}
