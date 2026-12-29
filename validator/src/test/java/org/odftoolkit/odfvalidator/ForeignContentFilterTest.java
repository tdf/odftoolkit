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
package org.odftoolkit.odfvalidator;

import static org.junit.Assert.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import org.odftoolkit.odfdom.dom.OdfDocumentNamespace;
import org.xml.sax.Attributes;
import org.xml.sax.helpers.AttributesImpl;

public class ForeignContentFilterTest {

  /** The database namespace belongs to ODF since version 1.2, but not to ODF 1.1. */
  @Test
  public void filterKeepsNamespacesOfItsOwnVersion() throws Exception {
    List<String> foreignElements = new ArrayList<>();
    ForeignContentFilter odf12Filter = createFilter(OdfVersion.V1_2, foreignElements);
    // creating a second filter must not change the first one
    createFilter(OdfVersion.V1_1, new ArrayList<>());

    odf12Filter.startElement(
      OdfDocumentNamespace.DB.getUri(), "data-source", "db:data-source", new AttributesImpl());

    assertEquals(Collections.emptyList(), foreignElements);
  }

  private static ForeignContentFilter createFilter(
    OdfVersion version, List<String> foreignElements) {
    Logger logger =
      new Logger(
        "test",
        "content.xml",
        new PrintStream(new ByteArrayOutputStream()),
        Logger.LogLevel.ERROR);
    return new ForeignContentFilter(
      logger,
      version,
      new ForeignContentListener() {
        @Override
        public void foreignElementDetected(
          String uri, String localName, String qName, Attributes attributes) {
          foreignElements.add(qName);
        }

        @Override
        public void foreignAttributeDetected(
          String uri, String localName, String qName, String value) {}
      });
  }
}
