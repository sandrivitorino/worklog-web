package com.worklog.worklog.entry;

import com.worklog.worklog.security.CurrentUser;
import com.worklog.worklog.user.AppUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

@RestController
@RequestMapping("/api/entries")
public class EntryController {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final EntryService entries;
    private final CurrentUser currentUser;

    public EntryController(EntryService entries, CurrentUser currentUser) {
        this.entries = entries;
        this.currentUser = currentUser;
    }

    @GetMapping("/today")
    public List<EntryDto> today() {
        AppUser u = currentUser.get();
        return entries.today(u).stream().map(e -> toDto(u, e)).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EntryDto add(@RequestBody TextBody body) {
        AppUser u = currentUser.get();
        return toDto(u, entries.add(u, body.text()));
    }

    @PutMapping("/{id}")
    public EntryDto edit(@PathVariable long id, @RequestBody TextBody body) {
        AppUser u = currentUser.get();
        return toDto(u, entries.edit(u, id, body.text()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        entries.delete(currentUser.get(), id);
    }

    static EntryDto toDto(AppUser u, Entry e) {
        return new EntryDto(e.getId(), TIME.format(e.getCreatedAt().atZone(ZoneId.of(u.getZone()))), e.getText());
    }

    public record TextBody(String text) {
    }
}
