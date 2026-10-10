package com.terranova.service;

import com.terranova.dto.request.FeedbackRequest;
import com.terranova.dto.response.FeedbackResponse;
import com.terranova.exception.NotFoundException;
import com.terranova.model.Feedback;
import com.terranova.model.Station;
import com.terranova.model.User;
import com.terranova.repository.FeedbackRepository;
import com.terranova.repository.StationRepository;
import com.terranova.repository.UserRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/** Station ratings and reviews. */
@Service
public class FeedbackService {

    private final FeedbackRepository feedbackRepository;
    private final StationRepository stationRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public FeedbackService(FeedbackRepository feedbackRepository, StationRepository stationRepository,
                           UserRepository userRepository, Clock clock) {
        this.feedbackRepository = feedbackRepository;
        this.stationRepository = stationRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    public FeedbackResponse create(String userId, FeedbackRequest req) {
        Station station = stationRepository.findById(req.stationId())
                .orElseThrow(() -> NotFoundException.of("Station", req.stationId()));
        User user = userRepository.findById(userId).orElseThrow(() -> NotFoundException.of("User", userId));
        Feedback f = new Feedback();
        f.setUserId(user.getId());
        f.setUserName(user.getName());
        f.setStationId(station.getId());
        f.setStationName(station.getName());
        f.setRating(req.rating());
        f.setComments(req.comments() == null ? "" : req.comments().trim());
        f.setCreatedAt(LocalDateTime.now(clock));
        return FeedbackResponse.from(feedbackRepository.save(f));
    }

    public List<FeedbackResponse> forStation(String stationId) {
        if (!stationRepository.existsById(stationId)) {
            throw NotFoundException.of("Station", stationId);
        }
        return feedbackRepository.findByStationIdOrderByCreatedAtDesc(stationId).stream()
                .map(FeedbackResponse::from).toList();
    }

    public List<FeedbackResponse> all() {
        return feedbackRepository.findAllByOrderByCreatedAtDesc().stream().map(FeedbackResponse::from).toList();
    }
}
