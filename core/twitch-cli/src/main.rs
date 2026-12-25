use std::time::Duration;
use twitch_core::models::ChatEvent;
use twitch_core::TwitchCore;

#[tokio::main]
async fn main() {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let Some(cmd) = args.first().map(String::as_str) else {
        print_usage();
        return;
    };

    let core = match TwitchCore::new() {
        Ok(c) => c,
        Err(err) => {
            eprintln!("init error: {err}");
            std::process::exit(1);
        }
    };

    match cmd {
        "ping" => println!("{}", twitch_core::core_ping("twitch-cli")),
        "top" => {
            let limit = args.get(1).and_then(|s| s.parse::<u32>().ok()).unwrap_or(10);
            let lang = args.get(2).map(String::as_str);
            match core.get_public_top_streams(limit, lang).await {
                Ok(streams) => {
                    for s in streams {
                        println!(
                            "{:<20} {:>7} viewers | {} — {}",
                            s.broadcaster_login, s.viewer_count, s.game_name, s.title
                        );
                    }
                }
                Err(err) => {
                    eprintln!("top error: {err}");
                    std::process::exit(1);
                }
            }
        }
        "search" => {
            let query = args.get(1).map(String::as_str).unwrap_or("");
            match core.search_channels(query, None, None, false).await {
                Ok(items) => {
                    for item in items {
                        let status = if item.is_live { "LIVE" } else { "OFF " };
                        println!(
                            "[{status}] {:<20} ({:>6}) | {} — {}",
                            item.broadcaster_login, item.viewer_count, item.game_name, item.title
                        );
                    }
                }
                Err(err) => {
                    eprintln!("search error: {err}");
                    std::process::exit(1);
                }
            }
        }
        "resolve" => {
            let Some(channel) = args.get(1) else {
                eprintln!("usage: twitch-cli resolve <channel>");
                std::process::exit(1);
            };
            match core.resolve_stream(channel, None).await {
                Ok(stream) => {
                    println!(
                        "Resolved {} via {} ({} variants):",
                        stream.channel_login,
                        stream.resolver_name,
                        stream.variants.len()
                    );
                    for v in &stream.variants {
                        println!(
                            "  - {:<18} {}x{} @ {:.0}fps ({} kbps)",
                            v.name,
                            v.width,
                            v.height,
                            v.fps,
                            v.bandwidth / 1000
                        );
                    }
                }
                Err(err) => {
                    eprintln!("resolve error: {err}");
                    std::process::exit(1);
                }
            }
        }
        "chat" => {
            let Some(channel) = args.get(1) else {
                eprintln!("usage: twitch-cli chat <channel> [seconds]");
                std::process::exit(1);
            };
            let secs = args.get(2).and_then(|s| s.parse::<u64>().ok()).unwrap_or(8);
            let handle = core.join_chat(channel.clone(), None, None);
            let deadline = tokio::time::Instant::now() + Duration::from_secs(secs);
            let mut count = 0usize;
            while tokio::time::Instant::now() < deadline {
                let events = handle.next_batch(Duration::from_millis(500), 25).await;
                for ev in events {
                    match ev {
                        ChatEvent::StateChanged(s) => println!("[state] {s:?}"),
                        ChatEvent::RoomStateChanged(rs) => println!("[roomstate] {rs:?}"),
                        ChatEvent::Notice(n) => println!("[notice] {n}"),
                        ChatEvent::HistoryRefresh(msgs) => {
                            println!("[emotes-refreshed] {} buffered messages updated", msgs.len());
                        }
                        ChatEvent::Message(m) => {
                            count += 1;
                            let emotes = m
                                .segments
                                .iter()
                                .filter(|s| {
                                    matches!(s, twitch_core::models::ChatSegment::Emote { .. })
                                })
                                .count();
                            println!(
                                "[{count}] {} (emotes={emotes}): {}",
                                m.display_name, m.raw_text
                            );
                        }
                    }
                }
            }
            handle.close().await;
            println!(
                "Closed chat #{channel}. Buffered history: {} messages.",
                handle.history_snapshot().await.len()
            );
        }
        _ => print_usage(),
    }
}

fn print_usage() {
    println!("twitch-cli commands:");
    println!("  ping");
    println!("  top [limit]");
    println!("  search <query>");
    println!("  resolve <channel>");
    println!("  chat <channel> [seconds]");
}
