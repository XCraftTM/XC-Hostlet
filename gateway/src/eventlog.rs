//! The connection log: which phone connected when and from which address. It holds personal data,
//! so it is kept in one file per day (UTC) and files older than a fixed number of days are deleted.

use std::io::Write;
use std::sync::OnceLock;
use std::time::{SystemTime, UNIX_EPOCH};

static CONFIG: OnceLock<(String, u64)> = OnceLock::new();

pub fn init(dir: String, days: u64) {
    let _ = std::fs::create_dir_all(&dir);
    let _ = CONFIG.set((dir, days.max(1)));
}

fn now() -> u64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0)
}

/// The calendar date of a day counted from 1970-01-01, as `YYYY-MM-DD`.
pub fn date(day: i64) -> String {
    let z = day + 719_468;
    let era = z.div_euclid(146_097);
    let doe = z.rem_euclid(146_097);
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = doy - (153 * mp + 2) / 5 + 1;
    let m = if mp < 10 { mp + 3 } else { mp - 9 };
    let y = yoe + era * 400 + if m <= 2 { 1 } else { 0 };
    format!("{y:04}-{m:02}-{d:02}")
}

pub fn write(line: &str) {
    let Some((dir, _)) = CONFIG.get() else { return };
    let t = now();
    let path = format!("{dir}/{}.log", date((t / 86_400) as i64));
    if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open(path) {
        let s = t % 86_400;
        let _ = writeln!(f, "{:02}:{:02}:{:02} {line}", s / 3600, s % 3600 / 60, s % 60);
    }
}

/// Deletes the files of days that lie further back than the configured number of days.
pub fn prune() {
    let Some((dir, days)) = CONFIG.get() else { return };
    let oldest = date((now() / 86_400) as i64 - *days as i64);
    let Ok(entries) = std::fs::read_dir(dir) else { return };
    for e in entries.flatten() {
        let name = e.file_name().to_string_lossy().into_owned();
        if let Some(day) = name.strip_suffix(".log")
            && day.len() == 10
            && day < oldest.as_str()
        {
            let _ = std::fs::remove_file(e.path());
        }
    }
}

#[cfg(test)]
mod tests {
    use super::date;

    #[test]
    fn log_dates() {
        assert_eq!(date(0), "1970-01-01");
        assert_eq!(date(19_782), "2024-02-29");
        assert_eq!(date(20_795), "2026-12-08");
    }
}
