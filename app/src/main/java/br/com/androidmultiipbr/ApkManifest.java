package br.com.androidmultiipbr;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Lê pacote, versão e nome do split direto do AndroidManifest.xml binário.
 * O PackageManager.getPackageArchiveInfo recusa um split sozinho, por isso não serve aqui.
 */
final class ApkManifest {
    private static final int STRING_POOL = 0x0001;
    private static final int RESOURCE_MAP = 0x0180;
    private static final int START_ELEMENT = 0x0102;
    private static final int VERSION_CODE = 0x0101021b;
    private static final int VERSION_CODE_MAJOR = 0x01010576;

    final String packageName;
    final long versionCode;
    /** null no APK principal. */
    final String splitName;

    private ApkManifest(String packageName, long versionCode, String splitName) {
        this.packageName = packageName;
        this.versionCode = versionCode;
        this.splitName = splitName;
    }

    static ApkManifest read(File apk) throws IOException {
        try (ZipFile zip = new ZipFile(apk)) {
            ZipEntry entry = zip.getEntry("AndroidManifest.xml");
            if (entry == null) throw new IOException("APK sem manifesto.");
            try (InputStream in = zip.getInputStream(entry)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) > 0; ) {
                    out.write(buffer, 0, n);
                    if (out.size() > 8 * 1024 * 1024) throw new IOException("Manifesto grande demais.");
                }
                return parse(out.toByteArray());
            }
        }
    }

    static ApkManifest parse(byte[] data) throws IOException {
        try {
            ByteBuffer xml = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            String[] strings = null;
            int[] resources = new int[0];
            int position = xml.getShort(2);
            while (position + 8 <= data.length) {
                int type = xml.getShort(position) & 0xffff;
                int header = xml.getShort(position + 2) & 0xffff;
                int size = xml.getInt(position + 4);
                if (size < 8 || size > data.length - position) break;
                if (type == STRING_POOL) {
                    strings = strings(xml, position, header);
                } else if (type == RESOURCE_MAP) {
                    resources = new int[(size - header) / 4];
                    for (int i = 0; i < resources.length; i++) resources[i] = xml.getInt(position + header + i * 4);
                } else if (type == START_ELEMENT && strings != null) {
                    // O primeiro elemento do manifesto é sempre <manifest>.
                    return manifest(xml, position + header, strings, resources);
                }
                position += size;
            }
        } catch (RuntimeException e) {
            throw new IOException("Manifesto inválido.", e);
        }
        throw new IOException("Manifesto inválido.");
    }

    private static ApkManifest manifest(ByteBuffer xml, int element, String[] strings, int[] resources)
            throws IOException {
        int start = xml.getShort(element + 8) & 0xffff;
        int attributeSize = xml.getShort(element + 10) & 0xffff;
        int count = xml.getShort(element + 12) & 0xffff;
        String packageName = null;
        String splitName = null;
        long minor = 0;
        long major = 0;
        for (int i = 0; i < count; i++) {
            int at = element + start + i * attributeSize;
            int name = xml.getInt(at + 4);
            int raw = xml.getInt(at + 8);
            int value = xml.getInt(at + 16);
            int resource = name < resources.length ? resources[name] : 0;
            if (resource == VERSION_CODE) minor = value & 0xffffffffL;
            else if (resource == VERSION_CODE_MAJOR) major = value & 0xffffffffL;
            else if ("package".equals(strings[name])) packageName = strings[raw];
            else if ("split".equals(strings[name])) splitName = strings[raw];
        }
        if (packageName == null) throw new IOException("Manifesto sem nome de pacote.");
        if (splitName != null && splitName.isEmpty()) splitName = null;
        return new ApkManifest(packageName, (major << 32) | minor, splitName);
    }

    private static String[] strings(ByteBuffer xml, int chunk, int header) {
        int count = xml.getInt(chunk + 8);
        boolean utf8 = (xml.getInt(chunk + 16) & 0x100) != 0;
        int base = chunk + xml.getInt(chunk + 20);
        String[] result = new String[count];
        for (int i = 0; i < count; i++) {
            int at = base + xml.getInt(chunk + header + i * 4);
            if (utf8) {
                at += (xml.get(at) & 0x80) != 0 ? 2 : 1; // tamanho em caracteres
                int length = xml.get(at++) & 0xff;
                if ((length & 0x80) != 0) length = ((length & 0x7f) << 8) | (xml.get(at++) & 0xff);
                result[i] = new String(xml.array(), at, length, StandardCharsets.UTF_8);
            } else {
                int length = xml.getShort(at) & 0xffff;
                at += 2;
                if ((length & 0x8000) != 0) {
                    length = ((length & 0x7fff) << 16) | (xml.getShort(at) & 0xffff);
                    at += 2;
                }
                result[i] = new String(xml.array(), at, length * 2, StandardCharsets.UTF_16LE);
            }
        }
        return result;
    }
}
