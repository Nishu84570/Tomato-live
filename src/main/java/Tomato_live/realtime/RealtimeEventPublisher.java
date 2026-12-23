package Tomato_live.realtime;

public interface RealtimeEventPublisher {

    void publish(RealtimeEvent event);

    void publishAfterCommit(RealtimeEvent event);
}