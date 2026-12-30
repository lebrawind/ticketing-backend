package com.khalouda.hotelhub.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.khalouda.hotelhub.model.entity.Booking;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface BookingRepository extends BaseMapper<Booking> {

    /**
     * Compare-and-set on the booking status. Returns 0 when the booking is no longer in
     * {@code from}: payment, cancellation, timeout release and refund all race on the same
     * row, and exactly one of them may win.
     */
    @Update("UPDATE booking SET status = #{to}, version = version + 1, updated_at = NOW() "
            + "WHERE id = #{id} AND status = #{from}")
    int transition(@Param("id") Long id, @Param("from") String from, @Param("to") String to);

    /** Moves a PAID booking to another session and ticket type; same compare-and-set rule. */
    @Update("UPDATE booking SET session_id = #{sessionId}, ticket_type_id = #{ticketTypeId}, "
            + "status = 'RESCHEDULED', version = version + 1, updated_at = NOW() "
            + "WHERE id = #{id} AND status = 'PAID'")
    int reschedule(@Param("id") Long id, @Param("sessionId") Long sessionId,
                   @Param("ticketTypeId") Long ticketTypeId);
}
