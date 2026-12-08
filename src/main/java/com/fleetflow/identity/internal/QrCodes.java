package com.fleetflow.identity.internal;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Gera o QR code como imagem PNG embutida na página (data URI). Assim não há arquivo no servidor
 * nem requisição extra, e o segredo nunca passa por uma URL (que ficaria em log e histórico). A CSP
 * já permite {@code img-src data:}.
 */
public final class QrCodes {

  private static final int PIXELS_PER_MODULE = 6;

  private QrCodes() {}

  public static String pngDataUri(String text) {
    try {
      BitMatrix matrix =
          new QRCodeWriter()
              .encode(
                  text,
                  BarcodeFormat.QR_CODE,
                  0,
                  0,
                  Map.of(
                      EncodeHintType.MARGIN, 2,
                      EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M));
      int size = matrix.getWidth() * PIXELS_PER_MODULE;
      BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
      for (int y = 0; y < size; y++) {
        for (int x = 0; x < size; x++) {
          boolean dark = matrix.get(x / PIXELS_PER_MODULE, y / PIXELS_PER_MODULE);
          image.setRGB(x, y, dark ? 0x000000 : 0xFFFFFF);
        }
      }
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      ImageIO.write(image, "png", out);
      return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    } catch (WriterException | IOException e) {
      throw new IllegalStateException("Não foi possível gerar o QR code", e);
    }
  }
}
