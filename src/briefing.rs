//! The welcome screen's briefing: who is home, the weather, what is due.
//! Built from facts the connectors already hold.

use serde::Serialize;

use crate::connectors::todoist::Task;
use crate::state::AppState;

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Briefing {
    pub greeting: String,
    pub date_label: String,
    pub summary: String,
    /// `hermes` or `facts`.
    pub summary_source: &'static str,
    pub weather: Option<Weather>,
    pub tasks_today: usize,
    pub tasks_overdue: usize,
    pub next_task: Option<NextTask>,
    pub people: Vec<Person>,
    pub highlights: Vec<HighlightValue>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Weather {
    pub condition: String,
    pub temperature: Option<f64>,
    pub unit: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct NextTask {
    pub id: String,
    pub content: String,
    /// `HH:MM` when the task has a time.
    pub time: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Person {
    /// The `person.*` entity, which a Home person tile refers to.
    pub entity_id: String,
    pub name: String,
    pub home: bool,
    /// The picture of the Alles user behind this person entity, if any.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub avatar: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct HighlightValue {
    pub entity_id: String,
    pub label: String,
    pub value: String,
    pub icon: Option<String>,
}

pub enum DueClass {
    Overdue,
    Today,
    Later,
}

/// Where a Todoist due date falls relative to `today` in `tz`.
pub fn classify(
    due: &str,
    today: jiff::civil::Date,
    tz: &jiff::tz::TimeZone,
) -> (DueClass, Option<String>) {
    let local: Option<jiff::civil::DateTime> = if due.ends_with('Z') {
        due.parse::<jiff::Timestamp>()
            .ok()
            .map(|ts| ts.to_zoned_datetime(tz.clone()).datetime())
    } else if due.len() > 10 {
        due.parse::<jiff::civil::DateTime>().ok()
    } else {
        None
    };
    let date = local.map(|dt| dt.date()).or_else(|| {
        due.get(..10)
            .and_then(|d| d.parse::<jiff::civil::Date>().ok())
    });
    let time = local.map(|dt| format!("{:02}:{:02}", dt.hour(), dt.minute()));
    let class = match date {
        Some(d) if d < today => DueClass::Overdue,
        Some(d) if d == today => DueClass::Today,
        _ => DueClass::Later,
    };
    (class, time)
}

fn greeting(hour: i8, name: &str) -> String {
    let part = match hour {
        0..=4 => "Still up",
        5..=11 => "Morning",
        12..=17 => "Afternoon",
        _ => "Evening",
    };
    format!("{part}, {name}.")
}

pub async fn build(state: &AppState, username: &str, tasks: &[Task]) -> Briefing {
    let now = jiff::ZonedDateTime::now().with_time_zone(state.timezone.clone());
    let today = now.date();
    let display_name = state
        .config
        .users
        .get(username)
        .map(|u| u.display_name.clone())
        .unwrap_or_else(|| username.to_owned());

    let mut tasks_today = 0;
    let mut tasks_overdue = 0;
    let mut next_task: Option<NextTask> = None;
    for task in tasks {
        let Some(due) = &task.due else { continue };
        let (class, time) = classify(&due.date, today, &state.timezone);
        match class {
            DueClass::Overdue => tasks_overdue += 1,
            DueClass::Today => {
                tasks_today += 1;
                let upcoming = time
                    .as_deref()
                    .is_some_and(|t| t >= now.strftime("%H:%M").to_string().as_str());
                if next_task.is_none()
                    || (upcoming && next_task.as_ref().is_some_and(|n| n.time.is_none()))
                {
                    next_task = Some(NextTask {
                        id: task.id.clone(),
                        content: task.content.clone(),
                        time,
                    });
                }
            }
            DueClass::Later => {}
        }
    }

    let mut weather = None;
    let mut people = Vec::new();
    let mut highlights = Vec::new();
    let user = state.config.users.get(username);
    if let (Some(ha), Some(config)) = (state.home_assistant_for(username), user) {
        if let Some(entity) = &config.weather_entity
            && let Some(w) = ha.state(entity).await
        {
            weather = Some(Weather {
                condition: crate::weather::condition(&w.state),
                temperature: w
                    .attributes
                    .get("temperature")
                    .and_then(serde_json::Value::as_f64),
                unit: w
                    .attributes
                    .get("temperature_unit")
                    .and_then(serde_json::Value::as_str)
                    .map(str::to_owned),
            });
        }
        // Everyone on the same Home Assistant who named their person entity
        // (shown by display name), then this user's extra `people`.
        let shared = config.home_assistant.as_deref().unwrap_or_default();
        let mut entities: Vec<(String, Option<String>, Option<&str>)> = state
            .config
            .users_of_home_assistant(shared)
            .filter_map(|name| {
                let u = &state.config.users[name];
                u.person
                    .clone()
                    .map(|p| (p, Some(u.display_name.clone()), Some(name)))
            })
            .collect();
        for person in &config.people {
            if !entities.iter().any(|(e, ..)| e == person) {
                entities.push((person.clone(), None, None));
            }
        }
        for (person, display_name, alles_user) in entities {
            if let Some(p) = ha.state(&person).await {
                // First names read better ("Bob is out").
                let name = display_name.unwrap_or_else(|| {
                    p.friendly_name
                        .as_deref()
                        .and_then(|n| n.split_whitespace().next())
                        .map(str::to_owned)
                        .unwrap_or_else(|| person.trim_start_matches("person.").to_owned())
                });
                let avatar = match alles_user {
                    Some(user) => crate::avatar::url_for(state, user).await.ok().flatten(),
                    None => None,
                };
                people.push(Person {
                    entity_id: person.clone(),
                    name,
                    home: p.state == "home",
                    avatar,
                });
            }
        }
        for highlight in &config.highlights {
            if let Some(h) = ha.state(&highlight.entity_id).await {
                let value = match &h.unit {
                    Some(unit) => format!("{}{}", h.state, unit),
                    None => h.state.clone(),
                };
                highlights.push(HighlightValue {
                    entity_id: highlight.entity_id.clone(),
                    label: highlight.label.clone(),
                    value,
                    icon: highlight.icon.clone(),
                });
            }
        }
    }

    let facts = facts_text(
        weather.as_ref(),
        tasks_today,
        tasks_overdue,
        &people,
        &display_name,
    );
    // Plain facts: a Hermes phrasing spent tokens on every change for no gain.
    let (summary, summary_source) = (facts, "facts");

    Briefing {
        greeting: greeting(now.hour(), &display_name),
        date_label: now.strftime("%A, %-d %B").to_string(),
        summary,
        summary_source,
        weather,
        tasks_today,
        tasks_overdue,
        next_task,
        people,
        highlights,
    }
}

fn facts_text(
    weather: Option<&Weather>,
    today: usize,
    overdue: usize,
    people: &[Person],
    me: &str,
) -> String {
    let mut parts = Vec::new();
    if let Some(w) = weather {
        let mut condition = w.condition.clone();
        if let Some(first) = condition.get_mut(..1) {
            first.make_ascii_uppercase();
        }
        match w.temperature {
            Some(t) => parts.push(format!(
                "{condition}, {t:.0}{}.",
                w.unit.as_deref().unwrap_or("°")
            )),
            None => parts.push(format!("{condition}.")),
        }
    }
    parts.push(match (today, overdue) {
        (0, 0) => "Nothing due today.".to_owned(),
        (t, 0) => format!("{t} task{} due today.", if t == 1 { "" } else { "s" }),
        (t, o) => format!("{t} due today, {o} overdue."),
    });
    let away: Vec<&str> = people
        .iter()
        .filter(|p| !p.home && p.name != me)
        .map(|p| p.name.as_str())
        .collect();
    if !people.is_empty() {
        if away.is_empty() {
            parts.push("Everyone is home.".to_owned());
        } else {
            parts.push(format!(
                "{} {} out.",
                away.join(" and "),
                if away.len() == 1 { "is" } else { "are" }
            ));
        }
    }
    parts.join(" ")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn classifies_due_dates() {
        let tz = jiff::tz::TimeZone::get("Europe/Berlin").unwrap();
        let today = jiff::civil::date(2026, 11, 28);
        assert!(matches!(
            classify("2026-11-27", today, &tz).0,
            DueClass::Overdue
        ));
        let (class, time) = classify("2026-11-28T10:30:00", today, &tz);
        assert!(matches!(class, DueClass::Today));
        assert_eq!(time.as_deref(), Some("10:30"));
        let (_, time) = classify("2026-11-28T09:00:00Z", today, &tz);
        assert_eq!(time.as_deref(), Some("10:00"));
        assert!(matches!(
            classify("2026-12-01", today, &tz).0,
            DueClass::Later
        ));
    }

    #[test]
    fn facts_read_naturally() {
        let people = vec![
            Person {
                entity_id: "person.alice".into(),
                name: "Alice".into(),
                home: true,
                avatar: None,
            },
            Person {
                entity_id: "person.bob".into(),
                name: "Bob".into(),
                home: false,
                avatar: None,
            },
        ];
        let weather = Weather {
            condition: "cloudy".into(),
            temperature: Some(4.4),
            unit: Some("°C".into()),
        };
        assert_eq!(
            facts_text(Some(&weather), 3, 1, &people, "Alice"),
            "Cloudy, 4°C. 3 due today, 1 overdue. Bob is out."
        );
        assert_eq!(greeting(8, "Bob"), "Morning, Bob.");
    }
}
