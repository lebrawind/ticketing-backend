package com.khalouda.hotelhub.repository;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * Cross-table consistency checks. Each query returns only the offending rows (capped),
 * so a healthy database costs a handful of index scans instead of one query per booking.
 */
@Mapper
public interface ReconciliationRepository {

    @Select("SELECT b.id FROM booking b WHERE b.status = 'PAID' AND NOT EXISTS "
            + "(SELECT 1 FROM payment p WHERE p.booking_id = b.id AND p.status = 'SUCCESSFUL') LIMIT #{limit}")
    List<Long> paidBookingsWithoutPayment(@Param("limit") int limit);

    /** Money was taken but the booking was released or never marked paid (payment vs. timeout race). */
    @Select("SELECT p.booking_id AS bookingId, p.id AS paymentId FROM payment p "
            + "JOIN booking b ON b.id = p.booking_id "
            + "WHERE p.status = 'SUCCESSFUL' AND b.status IN ('PENDING', 'CANCELLED') LIMIT #{limit}")
    List<Map<String, Object>> successfulPaymentsOnUnpaidBookings(@Param("limit") int limit);

    @Select("SELECT b.id FROM booking b WHERE b.status = 'REFUNDED' AND NOT EXISTS "
            + "(SELECT 1 FROM refund r WHERE r.booking_id = b.id AND r.status = 'SUCCESS') LIMIT #{limit}")
    List<Long> refundedBookingsWithoutRefund(@Param("limit") int limit);

    @Select("SELECT r.booking_id AS bookingId, r.id AS refundId FROM refund r "
            + "LEFT JOIN booking b ON b.id = r.booking_id "
            + "WHERE r.status = 'SUCCESS' AND (b.id IS NULL OR b.status <> 'REFUNDED') LIMIT #{limit}")
    List<Map<String, Object>> successRefundsOnNonRefundedBookings(@Param("limit") int limit);

    /** A refund may never pay out more than the booking cost. */
    @Select("SELECT r.booking_id AS bookingId, r.id AS refundId FROM refund r "
            + "JOIN booking b ON b.id = r.booking_id "
            + "WHERE r.status = 'SUCCESS' AND r.amount > b.amount LIMIT #{limit}")
    List<Map<String, Object>> refundsAboveBookingAmount(@Param("limit") int limit);

    /** Tickets sold per ticket type must equal the tickets held by live bookings. */
    @Select("SELECT t.id AS ticketTypeId, t.quota - t.remaining AS sold, COALESCE(s.held, 0) AS held "
            + "FROM ticket_type t LEFT JOIN ("
            + "  SELECT ticket_type_id, SUM(quantity) AS held FROM booking "
            + "  WHERE status IN ('PENDING', 'PAID', 'USED', 'RESCHEDULED') GROUP BY ticket_type_id"
            + ") s ON s.ticket_type_id = t.id "
            + "WHERE t.quota - t.remaining <> COALESCE(s.held, 0) LIMIT #{limit}")
    List<Map<String, Object>> ticketStockMismatches(@Param("limit") int limit);
}
