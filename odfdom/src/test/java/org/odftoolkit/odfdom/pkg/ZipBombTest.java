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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.utils.InputStreamStatistics;
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel;
import org.junit.Assert;
import org.junit.Test;
import org.odftoolkit.odfdom.doc.OdfDocument;

/** Tests the limits on how far a package entry may inflate. */
public class ZipBombTest {

  private static final String MANIFEST =
      "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
          + "<manifest:manifest"
          + " xmlns:manifest=\"urn:oasis:names:tc:opendocument:xmlns:manifest:1.0\""
          + " manifest:version=\"1.2\">"
          + "<manifest:file-entry manifest:full-path=\"/\""
          + " manifest:media-type=\"application/vnd.oasis.opendocument.spreadsheet\"/>"
          + "<manifest:file-entry manifest:full-path=\"content.xml\""
          + " manifest:media-type=\"text/xml\"/>"
          + "</manifest:manifest>";

  /** Writes a spreadsheet package whose content.xml holds the given body bytes. */
  private static byte[] createPackage(byte[] fill, int repeat) throws IOException {
    return createPackage(fill, repeat, null, null, null, 0);
  }

  /**
   * Writes a spreadsheet package whose content.xml holds the given body bytes, plus, if extraName
   * is not null, an entry of that name and manifest media type holding extraFill repeated
   * extraRepeat times.
   */
  private static byte[] createPackage(
      byte[] fill,
      int repeat,
      String extraName,
      String extraType,
      byte[] extraFill,
      int extraRepeat)
      throws IOException {
    String manifestEntries =
        extraName == null
            ? ""
            : "<manifest:file-entry manifest:full-path=\""
                + extraName
                + "\" manifest:media-type=\""
                + extraType
                + "\"/>";
    return createPackageWithManifestEntries(
        fill, repeat, extraName, manifestEntries, extraFill, extraRepeat);
  }

  /** As above, but with the extra manifest file-entry elements given as they are. */
  private static byte[] createPackageWithManifestEntries(
      byte[] fill,
      int repeat,
      String extraName,
      String manifestEntries,
      byte[] extraFill,
      int extraRepeat)
      throws IOException {
    ByteArrayOutputStream baout = new ByteArrayOutputStream();
    try (ZipArchiveOutputStream zout = new ZipArchiveOutputStream(baout)) {
      ZipArchiveEntry mimetype = new ZipArchiveEntry("mimetype");
      byte[] mediaType =
          OdfDocument.OdfMediaType.SPREADSHEET
              .getMediaTypeString()
              .getBytes(StandardCharsets.US_ASCII);
      mimetype.setMethod(ZipArchiveEntry.STORED);
      mimetype.setSize(mediaType.length);
      java.util.zip.CRC32 crc = new java.util.zip.CRC32();
      crc.update(mediaType);
      mimetype.setCrc(crc.getValue());
      zout.putArchiveEntry(mimetype);
      zout.write(mediaType);
      zout.closeArchiveEntry();

      zout.putArchiveEntry(new ZipArchiveEntry("META-INF/manifest.xml"));
      String manifest =
          MANIFEST.replace("</manifest:manifest>", manifestEntries + "</manifest:manifest>");
      zout.write(manifest.getBytes(StandardCharsets.UTF_8));
      zout.closeArchiveEntry();

      if (extraName != null) {
        zout.putArchiveEntry(new ZipArchiveEntry(extraName));
        for (int i = 0; i < extraRepeat; i++) {
          zout.write(extraFill);
        }
        zout.closeArchiveEntry();
      }

      zout.putArchiveEntry(new ZipArchiveEntry("content.xml"));
      zout.write(
          ("<?xml version=\"1.0\" encoding=\"UTF-8\"?><office:document-content"
                  + " xmlns:office=\"urn:oasis:names:tc:opendocument:xmlns:office:1.0\""
                  + " office:version=\"1.2\"><office:body><office:spreadsheet><!--")
              .getBytes(StandardCharsets.UTF_8));
      for (int i = 0; i < repeat; i++) {
        zout.write(fill);
      }
      zout.write(
          "--></office:spreadsheet></office:body></office:document-content>"
              .getBytes(StandardCharsets.UTF_8));
      zout.closeArchiveEntry();
    }
    return baout.toByteArray();
  }

  private static final int MB = 1024 * 1024;

  /** A package whose content.xml is 24 MB of spaces, compressed about 1000:1. */
  private static byte[] createBomb() throws IOException {
    byte[] spaces = new byte[MB];
    Arrays.fill(spaces, (byte) ' ');
    byte[] zip = createPackage(spaces, 24);
    Assert.assertTrue("test package should be small: " + zip.length, zip.length < MB);
    return zip;
  }

  /** A highly compressed content.xml is refused instead of being read into memory. */
  @Test
  public void testHighlyCompressedEntryIsRefused() throws Exception {
    OdfPackage pkg = OdfPackage.loadPackage(new ByteArrayInputStream(createBomb()));
    try {
      try {
        pkg.getBytes("content.xml");
        Assert.fail("content.xml inflates past the ratio limit and must be refused");
      } catch (UncheckedIOException expected) {
        Assert.assertTrue(expected.getCause() instanceof InflateLimitException);
        Assert.assertTrue(expected.getMessage().contains("'content.xml'"));
      }
      Assert.assertNotNull("the small manifest still loads", pkg.getBytes("META-INF/manifest.xml"));
    } finally {
      pkg.close();
    }
  }

  /** Saving a package with a refused entry fails, instead of writing that entry back empty. */
  @Test
  public void testSaveFailsOnRefusedEntry() throws Exception {
    OdfPackage pkg = OdfPackage.loadPackage(new ByteArrayInputStream(createBomb()));
    try {
      pkg.save(new ByteArrayOutputStream());
      Assert.fail("save must not write content.xml back empty");
    } catch (InflateLimitException expected) {
      Assert.assertTrue(expected.getMessage().contains("'content.xml'"));
    } finally {
      pkg.close();
    }
  }

  /**
   * A large single-colour image deflates about as far as a bomb (near 1030:1), so the ratio is not
   * checked for uncompressed media: such an image loads and saves in full.
   */
  @Test
  public void testSingleColourImageLoads() throws Exception {
    byte[] white = new byte[MB];
    Arrays.fill(white, (byte) 0xFF);
    int repeat = (int) (ZipHelper.DEFAULT_INFLATE_GRACE_SIZE / MB) + 4;
    String name = "Pictures/blank.bmp";
    byte[] digits = "0123456789".getBytes(StandardCharsets.US_ASCII);
    byte[] zip = createPackage(digits, 1, name, "image/bmp", white, repeat);
    Assert.assertTrue("test package should be small: " + zip.length, zip.length < MB);

    OdfPackage pkg = OdfPackage.loadPackage(new ByteArrayInputStream(zip));
    try {
      byte[] image = pkg.getBytes(name);
      Assert.assertNotNull(image);
      Assert.assertEquals((long) repeat * MB, image.length);
      ByteArrayOutputStream saved = new ByteArrayOutputStream();
      pkg.save(saved);
      Assert.assertTrue("the image should be saved deflated", saved.size() < MB);
      OdfPackage reloaded = OdfPackage.loadPackage(new ByteArrayInputStream(saved.toByteArray()));
      try {
        Assert.assertEquals((long) repeat * MB, reloaded.getBytes(name).length);
      } finally {
        reloaded.close();
      }
    } finally {
      pkg.close();
    }
  }

  /** The ratio is checked for every entry but uncompressed media the manifest doesn't call XML. */
  @Test
  public void testRatioCheckedEntries() {
    Assert.assertTrue(ZipHelper.isRatioChecked("content.xml", "text/xml"));
    Assert.assertTrue(ZipHelper.isRatioChecked("Object 1/styles.XML", null));
    Assert.assertTrue(ZipHelper.isRatioChecked("mimetype", null));
    Assert.assertTrue(ZipHelper.isRatioChecked("meta.bin", null));
    Assert.assertTrue(ZipHelper.isRatioChecked("Pictures/image.svg", "image/svg+xml"));
    Assert.assertTrue(ZipHelper.isRatioChecked("Pictures/data.bmp", "application/rdf+xml"));
    Assert.assertFalse(ZipHelper.isRatioChecked("Pictures/blank.bmp", "image/bmp"));
    Assert.assertFalse(ZipHelper.isRatioChecked("Pictures/scan.TIFF", null));
    Assert.assertFalse(ZipHelper.isRatioChecked("Media/sound.wav", "audio/wav"));
  }

  /** getContentDom and save report a refused content.xml as an IOException, every time. */
  @Test
  public void testContentDomFailsOnRefusedEntry() throws Exception {
    OdfDocument doc = OdfDocument.loadDocument(new ByteArrayInputStream(createBomb()));
    try {
      for (int attempt = 0; attempt < 2; attempt++) {
        try {
          doc.getContentDom();
          Assert.fail("content.xml inflates past the ratio limit and must be refused");
        } catch (InflateLimitException expected) {
          Assert.assertTrue(expected.getMessage().contains("'content.xml'"));
        }
      }
      try {
        doc.save(new ByteArrayOutputStream());
        Assert.fail("save must not write content.xml back empty");
      } catch (InflateLimitException expected) {
        Assert.assertTrue(expected.getMessage().contains("'content.xml'"));
      }
    } finally {
      doc.close();
    }
  }

  /**
   * getManifestRDFMetadata falls back to a directory entry's media type, and so does the check: an
   * image-named entry whose directory twin is declared RDF/XML is ratio-checked.
   */
  @Test
  public void testEntryDeclaredAsXmlThroughDirectoryEntryIsRefused() throws Exception {
    byte[] spaces = new byte[MB];
    Arrays.fill(spaces, (byte) ' ');
    byte[] digits = "0123456789".getBytes(StandardCharsets.US_ASCII);
    String name = "Pictures/data.bmp";
    String entries =
        "<manifest:file-entry manifest:full-path=\""
            + name
            + "\"/><manifest:file-entry manifest:full-path=\""
            + name
            + "/\" manifest:media-type=\"application/rdf+xml\"/>";
    byte[] zip = createPackageWithManifestEntries(digits, 1, name, entries, spaces, 24);
    OdfDocument doc = OdfDocument.loadDocument(new ByteArrayInputStream(zip));
    try {
      doc.getManifestRDFMetadata();
      Assert.fail(name + " is parsed as RDF/XML and must be ratio-checked");
    } catch (InflateLimitException expected) {
      Assert.assertTrue(expected.getMessage().contains("'" + name + "'"));
    } finally {
      doc.close();
    }
  }

  /** The total size limit, off by default, refuses an image the ratio check lets through. */
  @Test
  public void testMaxEntrySizeRefusesImage() throws Exception {
    byte[] white = new byte[MB];
    Arrays.fill(white, (byte) 0xFF);
    byte[] digits = "0123456789".getBytes(StandardCharsets.US_ASCII);
    String name = "Pictures/blank.bmp";
    byte[] zip = createPackage(digits, 1, name, "image/bmp", white, 20);
    String old = System.getProperty(ZipHelper.PROPERTY_MAX_ENTRY_SIZE);
    System.setProperty(ZipHelper.PROPERTY_MAX_ENTRY_SIZE, String.valueOf(8 * MB));
    try {
      OdfPackage pkg = OdfPackage.loadPackage(new ByteArrayInputStream(zip));
      try {
        pkg.getBytes(name);
        Assert.fail(name + " inflates past " + ZipHelper.PROPERTY_MAX_ENTRY_SIZE);
      } catch (UncheckedIOException expected) {
        Assert.assertTrue(expected.getCause() instanceof InflateLimitException);
      } finally {
        pkg.close();
      }
    } finally {
      if (old == null) {
        System.clearProperty(ZipHelper.PROPERTY_MAX_ENTRY_SIZE);
      } else {
        System.setProperty(ZipHelper.PROPERTY_MAX_ENTRY_SIZE, old);
      }
    }
  }

  /** An entry the manifest calls XML is ratio-checked whatever its name. */
  @Test
  public void testEntryDeclaredAsXmlIsRefused() throws Exception {
    byte[] spaces = new byte[MB];
    Arrays.fill(spaces, (byte) ' ');
    byte[] digits = "0123456789".getBytes(StandardCharsets.US_ASCII);
    String name = "Pictures/data.bmp";
    byte[] zip = createPackage(digits, 1, name, "application/rdf+xml", spaces, 24);
    OdfPackage pkg = OdfPackage.loadPackage(new ByteArrayInputStream(zip));
    try {
      pkg.getBytes(name);
      Assert.fail(name + " is declared as RDF/XML and must be ratio-checked");
    } catch (UncheckedIOException expected) {
      Assert.assertTrue(expected.getMessage().contains("'" + name + "'"));
    } finally {
      pkg.close();
    }
  }

  /** The system property can turn the ratio check off; it is read each time an entry is opened. */
  @Test
  public void testRatioCheckCanBeTurnedOff() throws Exception {
    String old = System.getProperty(ZipHelper.PROPERTY_MAX_INFLATE_RATIO);
    System.setProperty(ZipHelper.PROPERTY_MAX_INFLATE_RATIO, "0");
    try {
      OdfPackage pkg = OdfPackage.loadPackage(new ByteArrayInputStream(createBomb()));
      try {
        byte[] content = pkg.getBytes("content.xml");
        Assert.assertNotNull(content);
        Assert.assertTrue(content.length > 24 * MB);
      } finally {
        pkg.close();
      }
    } finally {
      if (old == null) {
        System.clearProperty(ZipHelper.PROPERTY_MAX_INFLATE_RATIO);
      } else {
        System.setProperty(ZipHelper.PROPERTY_MAX_INFLATE_RATIO, old);
      }
    }
  }

  /** A large entry that compresses normally still loads in full, past the grace size. */
  @Test
  public void testNormallyCompressedEntryLoads() throws Exception {
    // random digits compress to under half: far below the ratio limit
    byte[] digits = new byte[MB];
    Random random = new Random(42);
    for (int i = 0; i < digits.length; i++) {
      digits[i] = (byte) ('0' + random.nextInt(10));
    }
    int repeat = (int) (ZipHelper.DEFAULT_INFLATE_GRACE_SIZE / MB) + 2;
    byte[] zip = createPackage(digits, repeat);

    OdfPackage pkg = OdfPackage.loadPackage(new ByteArrayInputStream(zip));
    try {
      byte[] content = pkg.getBytes("content.xml");
      Assert.assertNotNull(content);
      Assert.assertTrue(content.length > repeat * digits.length);
    } finally {
      pkg.close();
    }
  }

  /** commons-compress reports the compressed bytes it read, for deflated and stored entries. */
  @Test
  public void testArchiveStreamsReportCompressedCount() throws Exception {
    byte[] zip = createBomb();
    try (ZipFile zipFile =
        new ZipFile.Builder().setSeekableByteChannel(new SeekableInMemoryByteChannel(zip)).get()) {
      for (String name : new String[] {"mimetype", "content.xml"}) {
        InputStream in = zipFile.getInputStream(zipFile.getEntry(name));
        Assert.assertTrue(name, in instanceof InputStreamStatistics);
        in.close();
      }
    }
  }

  /** The stream itself enforces the ratio after the grace size, and the total size. */
  @Test
  public void testInflateLimitInputStream() throws Exception {
    byte[] data = new byte[1000];

    // ratio 10: exactly 10 times the compressed size is allowed, one byte more is not
    assertReadsAll(new ZipHelper.InflateLimitInputStream(stream(data), "a", 100, 10, 0, 0));
    assertRefused(new ZipHelper.InflateLimitInputStream(stream(data), "b", 99, 10, 0, 0));
    // within the grace size the ratio is not checked
    assertReadsAll(new ZipHelper.InflateLimitInputStream(stream(data), "c", 50, 10, 0, 1000));
    assertRefused(new ZipHelper.InflateLimitInputStream(stream(data), "d", 50, 10, 0, 999));
    // a ratio of 0 turns the check off, and so does an unknown compressed size
    assertReadsAll(new ZipHelper.InflateLimitInputStream(stream(data), "e", 1, 0, 0, 0));
    assertReadsAll(new ZipHelper.InflateLimitInputStream(stream(data), "f", -1, 10, 0, 0));
    // the total size limit, which is off at 0
    assertReadsAll(new ZipHelper.InflateLimitInputStream(stream(data), "g", -1, 0, 1000, 0));
    assertRefused(new ZipHelper.InflateLimitInputStream(stream(data), "h", -1, 0, 999, 0));
    // single-byte reads and skips are counted too
    InputStream in = new ZipHelper.InflateLimitInputStream(stream(data), "i", -1, 0, 10, 0);
    try {
      for (int i = 0; i < 11; i++) {
        in.read();
      }
      Assert.fail("expected the total size limit to trip on single-byte reads");
    } catch (InflateLimitException expected) {
      Assert.assertTrue(expected.getMessage().contains("'i'"));
    }
    InputStream skipping = new ZipHelper.InflateLimitInputStream(stream(data), "j", -1, 0, 10, 0);
    try {
      skipping.skip(11);
      Assert.fail("expected the total size limit to trip on skip");
    } catch (InflateLimitException expected) {
      // expected
    }
  }

  /** The compressed count the stream reports wins over the size in the entry's header. */
  @Test
  public void testReportedCompressedCountIsUsed() throws Exception {
    byte[] data = new byte[1000];
    // the header claims a large compressed size, but only 10 bytes were really read
    assertRefused(
        new ZipHelper.InflateLimitInputStream(
            new CountingStream(data, 10), "k", 1 << 20, 10, 0, 0));
    assertReadsAll(
        new ZipHelper.InflateLimitInputStream(new CountingStream(data, 100), "l", 1, 10, 0, 0));
  }

  /** A stream that reports a fixed compressed count, as commons-compress streams do. */
  private static final class CountingStream extends ByteArrayInputStream
      implements InputStreamStatistics {
    private final long mCompressed;

    CountingStream(byte[] data, long compressed) {
      super(data);
      mCompressed = compressed;
    }

    @Override
    public long getCompressedCount() {
      return mCompressed;
    }

    @Override
    public long getUncompressedCount() {
      return pos;
    }
  }

  private static InputStream stream(byte[] data) {
    return new ByteArrayInputStream(data);
  }

  private static void assertReadsAll(InputStream in) throws IOException {
    Assert.assertEquals(1000, in.readAllBytes().length);
  }

  private static void assertRefused(InputStream in) throws IOException {
    try {
      in.readAllBytes();
      Assert.fail("expected the inflate limit to refuse the entry");
    } catch (InflateLimitException expected) {
      // expected
    }
  }
}
