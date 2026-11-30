package com.chengxinjian.rewards;

import java.sql.*;
import java.time.Instant;
import java.util.List;

// Orders and physical claims share the same key. Both projections read one shipment row.
record FulfillmentState(String shipmentId,boolean received,int version,Instant updated) {
    static String withShipment(String table) {
        return " FROM (SELECT source.*,s.id AS shipment_id,s.version AS shipment_version,"+
            "s.updated_at AS shipment_updated,s.received_at FROM "+table+
            " source LEFT JOIN physical_reward_shipment s ON s.order_id=source.id) r ";
    }
    static FulfillmentState read(ResultSet row) throws SQLException {
        var latest=row.getTimestamp("shipment_updated");
        if (latest==null) latest=row.getTimestamp("created_at");
        return new FulfillmentState(row.getString("shipment_id"),row.getTimestamp("received_at")!=null,
            1+row.getInt("shipment_version"),latest.toInstant());
    }
    String claimStatus() {
        if (received) return "completed";
        return shipmentId==null?"processing":"shipped";
    }
    List<String> actions() {
        if (shipmentId==null) return List.of();
        return received?List.of("track"):List.of("track","confirm_receipt");
    }
}
