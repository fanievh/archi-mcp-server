package net.vheerden.archi.mcp.model.routing;

import java.util.List;

/**
 * Connection-label widths measured on Archi's own render, so the width estimate is tested against what Archi draws
 * and not against itself.
 *
 * <p><b>How.</b> Archi 5.12 on macOS (Apple silicon), default connection font, {@code export-view} PNG at scale 1.
 * Each view was exported twice, with one label shown and with it hidden; the pixels that are darker with the label
 * are its ink, and the width is that of their bounding box, accurate to 1 px. Windows and Linux draw another font
 * and are <b>not</b> measured.</p>
 *
 * <p>{@link #VIEW_LABELS} are the 33 different texts of the 66 named connections on seven views, each measured as a
 * Source, a Middle and a Target label (the widest of the readings is kept; they differ by at most 1 px). {@link
 * #UNSEEN_LABELS} are 28 more texts that were not used to choose the estimate, with capitals, digits and
 * punctuation the views have little of.</p>
 */
final class RenderedLabelWidths {

    /** A label text and the width in px of its drawn ink. */
    record Row(String text, int inkWidth) {}

    static final List<Row> VIEW_LABELS = List.of(
            new Row("owns", 30),
            new Row("HTTPS", 36),
            new Row("closes", 35),
            new Row("TLS 5432", 53),
            new Row("backstop", 51),
            new Row("mTLS 9094", 64),
            new Row("mitigates", 52),
            new Row("Bacs files", 52),
            new Row("txn stream", 62),
            new Row("deposit events", 84),
            new Row("payment events", 90),
            new Row("event ingestion", 88),
            new Row("security events", 85),
            new Row("statement files", 85),
            new Row("card auth events", 96),
            new Row("payment postings", 102),
            new Row("behavioural events", 107),
            new Row("export inline only", 102),
            new Row("login & SCA events", 108),
            new Row("CDC ledger postings", 119),
            new Row("KYC decision events", 115),
            new Row("closes when enabled", 120),
            new Row("removes write tools", 113),
            new Row("storage replication", 108),
            new Row("sub-ledger postings", 117),
            new Row("loan decision events", 117),
            new Row("supplies bureau data", 121),
            new Row("exposure banner warns", 136),
            new Row("partition replication", 113),
            new Row("provides scheme rails", 125),
            new Row("customer change events", 141),
            new Row("real-time notifications", 129),
            new Row("closes while bind is loopback", 170));

    static final List<Row> UNSEEN_LABELS = List.of(
            new Row("API", 18),
            new Row("JDBC", 28),
            new Row("SFTP", 27),
            new Row("uses", 25),
            new Row("reads", 30),
            new Row("serves", 35),
            new Row("approves", 52),
            new Row("triggers", 45),
            new Row("HTTPS 443", 62),
            new Row("MQTT 8883", 67),
            new Row("REST / JSON", 69),
            new Row("invoice PDF", 65),
            new Row("customer data", 83),
            new Row("flow of funds", 76),
            new Row("submits order", 81),
            new Row("account opened", 92),
            new Row("OAuth 2.0 token", 96),
            new Row("SOAP/XML request", 109),
            new Row("writes audit log", 90),
            new Row("WebSocket updates", 112),
            new Row("nightly batch file", 96),
            new Row("PAYMENT CONFIRMATION", 149),
            new Row("replicates to DR site", 115),
            new Row("sends confirmation to", 126),
            new Row("illicit traffic filter", 96),
            new Row("mutual TLS via gateway", 135),
            new Row("will be retired by 2027", 132),
            new Row("publishes inventory level", 143));

    private RenderedLabelWidths() {
    }
}
