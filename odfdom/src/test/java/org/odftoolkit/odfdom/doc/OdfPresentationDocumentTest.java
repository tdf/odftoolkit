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
package org.odftoolkit.odfdom.doc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.Test;
import org.odftoolkit.odfdom.dom.element.OdfStylePropertiesBase;
import org.odftoolkit.odfdom.dom.element.draw.DrawFrameElement;
import org.odftoolkit.odfdom.dom.element.draw.DrawPageElement;
import org.odftoolkit.odfdom.dom.element.style.StyleMasterPageElement;
import org.odftoolkit.odfdom.dom.element.style.StyleStyleElement;
import org.odftoolkit.odfdom.dom.element.style.StyleTextPropertiesElement;
import org.odftoolkit.odfdom.dom.element.text.TextPElement;
import org.odftoolkit.odfdom.dom.style.OdfStyleFamily;
import org.odftoolkit.odfdom.incubator.doc.style.OdfStyle;
import org.odftoolkit.odfdom.pkg.OdfFileDom;
import org.odftoolkit.odfdom.utils.ResourceUtilities;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

public class OdfPresentationDocumentTest {

  private static final String RED = "#ff0000";
  private static final String GREEN = "#00ff00";
  private static final String BLUE = "#0000ff";

  @Test
  public void appendedSlidesKeepTheirStyles() throws Exception {
    OdfPresentationDocument target = OdfPresentationDocument.newPresentationDocument();
    addText(firstSlide(target).newDrawFrameElement(), "target", "P1", BLUE);
    OdfPresentationDocument source = OdfPresentationDocument.newPresentationDocument();
    addText(firstSlide(source).newDrawFrameElement(), "source 1", "P1", RED);
    addText(firstSlide(source).newDrawFrameElement(), "source 2", "P2", GREEN);

    target.appendPresentation(source);

    assertEquals(BLUE, getColor(target.getContentDom(), "target"));
    assertEquals(RED, getColor(target.getContentDom(), "source 1"));
    assertEquals(GREEN, getColor(target.getContentDom(), "source 2"));
  }

  @Test
  public void appendedSlidesKeepStylesWithSameContent() throws Exception {
    OdfPresentationDocument target = OdfPresentationDocument.newPresentationDocument();
    OdfPresentationDocument source = OdfPresentationDocument.newPresentationDocument();
    addText(firstSlide(source).newDrawFrameElement(), "source 1", "A", RED);
    addText(firstSlide(source).newDrawFrameElement(), "source 2", "B", RED);

    target.appendPresentation(source);

    assertEquals(RED, getColor(target.getContentDom(), "source 1"));
    assertEquals(RED, getColor(target.getContentDom(), "source 2"));
  }

  @Test
  public void slideAndMasterPageCanUseTheSameStyleName() throws Exception {
    OdfPresentationDocument target = OdfPresentationDocument.newPresentationDocument();
    OdfPresentationDocument source = OdfPresentationDocument.newPresentationDocument();
    StyleMasterPageElement masterPage =
      source
        .getOfficeMasterStyles()
        .getMasterPage(firstSlide(source).getDrawMasterPageNameAttribute());
    addText(firstSlide(source).newDrawFrameElement(), "slide", "A", RED);
    addText(masterPage.newDrawFrameElement(), "master page", "A", GREEN);

    target.appendPresentation(source);

    assertEquals(RED, getColor(target.getContentDom(), "slide"));
    assertEquals(GREEN, getColor(target.getStylesDom(), "master page"));
  }

  @Test
  public void appendedStylesContainAtMostOneListStyle() throws Exception {
    OdfPresentationDocument target = loadPresentation();

    target.appendPresentation(loadPresentation());

    NodeList listStyles = target.getStylesDom().getElementsByTagName("text:list-style");
    for (int i = 0; i < listStyles.getLength(); i++) {
      Node listStyle = listStyles.item(i);
      if (listStyle.getParentNode() instanceof OdfStylePropertiesBase) {
        assertNull(listStyle.getNextSibling());
      }
    }
  }

  @Test
  public void copyingTheSameSlideAgainDoesNotDuplicateStyles() throws Exception {
    OdfPresentationDocument target = OdfPresentationDocument.newPresentationDocument();
    OdfPresentationDocument source = OdfPresentationDocument.newPresentationDocument();
    addText(firstSlide(source).newDrawFrameElement(), "source", "A", RED);

    for (int i = 0; i < 3; i++) {
      target.copyForeignSlide(1, source, 0);
    }

    Set<String> styleNames = new HashSet<>();
    NodeList styles = target.getContentDom().getAutomaticStyles().getChildNodes();
    for (int i = 0; i < styles.getLength(); i++) {
      String styleName = ((StyleStyleElement) styles.item(i)).getStyleNameAttribute();
      assertTrue("Duplicate style " + styleName, styleNames.add(styleName));
    }
  }

  private static OdfPresentationDocument loadPresentation() throws Exception {
    return OdfPresentationDocument.loadDocument(
      ResourceUtilities.getTestInputAsStream("presentation.odp"));
  }

  private static DrawPageElement firstSlide(OdfPresentationDocument document) {
    return document.getSlideByIndex(0).getOdfElement();
  }

  private static void addText(DrawFrameElement frame, String text, String styleName, String color) {
    TextPElement paragraph = frame.newDrawTextBoxElement().newTextPElement();
    paragraph.setTextContent(text);

    OdfStyle style = new OdfStyle((OdfFileDom) frame.getOwnerDocument());
    style.setStyleNameAttribute(styleName);
    style.setStyleFamilyAttribute(OdfStyleFamily.Paragraph.getName());
    style.setProperty(StyleTextPropertiesElement.Color, color);
    paragraph.getOrCreateAutomaticStyles().appendChild(style);
    paragraph.setStyleName(styleName);
  }

  private static String getColor(OdfFileDom dom, String text) {
    NodeList paragraphs = dom.getElementsByTagName("text:p");
    for (int i = 0; i < paragraphs.getLength(); i++) {
      TextPElement paragraph = (TextPElement) paragraphs.item(i);
      if (text.equals(paragraph.getTextContent())) {
        OdfStyle style =
          paragraph
            .getAutomaticStyles()
            .getStyle(paragraph.getStyleName(), OdfStyleFamily.Paragraph);
        assertNotNull("The style of \"" + text + "\" is missing", style);
        return style.getProperty(StyleTextPropertiesElement.Color);
      }
    }
    throw new AssertionError("Text not found: " + text);
  }
}
