package dev.replayforge;

import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api")
class Api {
  record View(History.Summary summary, boolean running, List<Model.Operation> operations) {}

  private final History history;
  private final Runner runner;

  Api(History history, Runner runner) {
    this.history = history;
    this.runner = runner;
  }

  @GetMapping("/scenarios")
  List<Scenario> scenarios() {
    return history.scenarios();
  }

  @PostMapping("/scenarios")
  Scenario save(@RequestBody Scenario scenario) {
    history.save(scenario);
    return scenario;
  }

  @GetMapping("/runs")
  List<History.Summary> runs() {
    return history.list();
  }

  @PostMapping("/runs")
  UUID create(@RequestBody Scenario scenario) {
    return history.create(scenario);
  }

  @GetMapping("/runs/{id}")
  View view(@PathVariable UUID id, @RequestParam(defaultValue = "0") long after) {
    synchronized (runner) {
      return new View(history.get(id), runner.running(id), history.read(id, after));
    }
  }

  @PostMapping("/runs/{id}/control/{action}")
  UUID control(
      @PathVariable UUID id,
      @PathVariable String action,
      @RequestParam(defaultValue = "5") int speed) {
    return runner.command(id, action, speed);
  }

  @GetMapping(value = "/runs/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  SseEmitter stream(@PathVariable UUID id) {
    return runner.subscribe(id);
  }

  @PostMapping("/runs/{id}/replay")
  Replay replay(@PathVariable UUID id) {
    return runner.replay(id);
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ProblemDetail invalid(IllegalArgumentException ex) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
  }

  @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
  ProblemDetail malformed(Exception ex) {
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.BAD_REQUEST,
        ex.getCause() != null && ex.getCause().getCause() instanceof IllegalArgumentException cause
            ? cause.getMessage()
            : "Invalid scenario JSON. Check field names, numbers and failure types.");
  }

  @ExceptionHandler(NoSuchElementException.class)
  ProblemDetail missing() {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Run not found");
  }
}
