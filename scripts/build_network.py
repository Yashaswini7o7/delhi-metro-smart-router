"""
Builds the metro network CSVs used by both services.

Why a script instead of hand-typed CSVs?
  - The network is defined once, as ordered station sequences per line.
  - Connections (edges) are derived from those sequences, so you can't
    accidentally create a one-way edge or a typo'd station name.
  - Swapping in official DMRC GTFS data later means replacing only this file.

NOTE: This is a SUBSET of the Delhi Metro (~120 stations across 7 lines).
Inter-station distances are APPROXIMATE (good enough for routing logic and
fare slabs, not for official use). Replace with GTFS shapes for exact values.

Run:  python scripts/build_network.py
"""
import csv
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUTPUTS = [
    ROOT / "metro-router" / "src" / "main" / "resources" / "data",
    ROOT / "crowd-forecaster" / "data",
]

# line -> list of (station, distance_km_to_previous_station)
LINES = {
    "YELLOW": [
        ("Vishwavidyalaya", 0), ("Vidhan Sabha", 1.0), ("Civil Lines", 1.3),
        ("Kashmere Gate", 1.1), ("Chandni Chowk", 1.4), ("Chawri Bazar", 1.0),
        ("New Delhi", 0.8), ("Rajiv Chowk", 1.1), ("Patel Chowk", 1.3),
        ("Central Secretariat", 0.9), ("Udyog Bhawan", 0.3), ("Lok Kalyan Marg", 1.6),
        ("Jor Bagh", 1.2), ("Dilli Haat INA", 1.3), ("AIIMS", 0.8), ("Green Park", 1.0),
        ("Hauz Khas", 1.8), ("Malviya Nagar", 1.7), ("Saket", 0.9), ("Qutab Minar", 1.7),
        ("Chhatarpur", 1.3), ("Sultanpur", 1.6), ("Ghitorni", 1.3), ("Arjan Garh", 2.7),
        ("Guru Dronacharya", 2.3), ("Sikanderpur", 1.0), ("MG Road", 1.2),
        ("IFFCO Chowk", 1.1), ("Millennium City Centre Gurugram", 1.5),
    ],
    "BLUE": [
        ("Dwarka Sector 21", 0), ("Dwarka Sector 8", 1.0), ("Dwarka Sector 9", 1.0),
        ("Dwarka Sector 10", 1.0), ("Dwarka Sector 11", 1.0), ("Dwarka Sector 12", 0.9),
        ("Dwarka Sector 13", 0.9), ("Dwarka Sector 14", 0.8), ("Dwarka", 1.1),
        ("Dwarka Mor", 1.0), ("Nawada", 1.0), ("Uttam Nagar West", 1.0),
        ("Uttam Nagar East", 0.8), ("Janakpuri West", 0.9), ("Janakpuri East", 1.0),
        ("Tilak Nagar", 1.1), ("Subhash Nagar", 1.0), ("Tagore Garden", 0.9),
        ("Rajouri Garden", 1.0), ("Ramesh Nagar", 1.0), ("Moti Nagar", 1.2),
        ("Kirti Nagar", 0.9), ("Shadipur", 0.8), ("Patel Nagar", 1.2),
        ("Rajendra Place", 0.9), ("Karol Bagh", 1.0), ("Jhandewalan", 1.2),
        ("RK Ashram Marg", 0.8), ("Rajiv Chowk", 1.2), ("Barakhamba Road", 0.7),
        ("Mandi House", 1.0), ("Supreme Court", 0.8), ("Indraprastha", 0.8),
        ("Yamuna Bank", 2.0), ("Akshardham", 1.3), ("Mayur Vihar Phase-1", 1.8),
        ("Mayur Vihar Extension", 1.2), ("New Ashok Nagar", 0.9), ("Noida Sector 15", 1.1),
        ("Noida Sector 16", 1.1), ("Noida Sector 18", 1.1), ("Botanical Garden", 1.1),
    ],
    "VIOLET": [
        ("Kashmere Gate", 0), ("Lal Qila", 1.5), ("Jama Masjid", 0.8), ("Delhi Gate", 1.4),
        ("ITO", 1.3), ("Mandi House", 0.8), ("Janpath", 1.4), ("Central Secretariat", 1.3),
        ("Khan Market", 2.1), ("JLN Stadium", 1.4), ("Jangpura", 0.9), ("Lajpat Nagar", 1.5),
        ("Moolchand", 0.8), ("Kailash Colony", 1.2), ("Nehru Place", 0.9),
        ("Kalkaji Mandir", 1.0), ("Govind Puri", 1.0), ("Harkesh Nagar Okhla", 1.1),
        ("Jasola Apollo", 0.9), ("Sarita Vihar", 1.0), ("Mohan Estate", 1.1),
        ("Tughlakabad", 1.3), ("Badarpur Border", 1.2),
    ],
    "PINK": [
        ("Rajouri Garden", 0), ("Mayapuri", 1.6), ("Naraina Vihar", 1.4), ("Delhi Cantt", 2.3),
        ("Durgabai Deshmukh South Campus", 2.6), ("Sir M. Vishweshwaraiah Moti Bagh", 1.4),
        ("Bhikaji Cama Place", 1.2), ("Sarojini Nagar", 1.3), ("Dilli Haat INA", 1.0),
        ("South Extension", 1.4), ("Lajpat Nagar", 1.2), ("Vinobapuri", 1.0), ("Ashram", 1.0),
        ("Sarai Kale Khan Nizamuddin", 1.4), ("Mayur Vihar Phase-1", 2.5),
    ],
    "MAGENTA": [
        ("Janakpuri West", 0), ("Dabri Mor", 1.3), ("Dashrath Puri", 1.0), ("Palam", 1.3),
        ("Sadar Bazaar Cantonment", 2.0), ("Terminal 1 IGI Airport", 2.0),
        ("Shankar Vihar", 2.9), ("Vasant Vihar", 2.4), ("Munirka", 1.1), ("RK Puram", 1.3),
        ("IIT Delhi", 1.5), ("Hauz Khas", 1.2), ("Panchsheel Park", 1.4), ("Chirag Delhi", 1.2),
        ("Greater Kailash", 1.2), ("Nehru Enclave", 1.0), ("Kalkaji Mandir", 1.1),
        ("Okhla NSIC", 1.2), ("Sukhdev Vihar", 1.3), ("Jamia Millia Islamia", 1.2),
        ("Okhla Vihar", 1.0), ("Jasola Vihar Shaheen Bagh", 1.4), ("Kalindi Kunj", 1.6),
        ("Okhla Bird Sanctuary", 1.5), ("Botanical Garden", 1.8),
    ],
    "AIRPORT_EXPRESS": [
        ("New Delhi", 0), ("Shivaji Stadium", 1.9), ("Dhaula Kuan", 6.5),
        ("Delhi Aerocity", 7.3), ("IGI Airport", 3.6), ("Dwarka Sector 21", 3.7),
    ],
    "RED": [
        ("Inderlok", 0), ("Shastri Nagar", 1.2), ("Pratap Nagar", 1.7), ("Pul Bangash", 0.9),
        ("Tis Hazari", 1.1), ("Kashmere Gate", 1.1), ("Shastri Park", 2.2),
        ("Seelampur", 1.6), ("Welcome", 1.1),
    ],
}

# Station "type" drives the synthetic ridership pattern in the crowd simulator
# (office stations peak in the morning *exits* and evening *entries*, markets peak
# in the evening and on weekends, etc.). Anything not listed is RESIDENTIAL.
CATEGORIES = {
    "OFFICE": [
        "Rajiv Chowk", "Barakhamba Road", "Central Secretariat", "Udyog Bhawan", "Patel Chowk",
        "Janpath", "Mandi House", "ITO", "Nehru Place", "Sikanderpur", "MG Road", "IFFCO Chowk",
        "Millennium City Centre Gurugram", "Noida Sector 15", "Noida Sector 16", "Jasola Apollo",
        "Okhla NSIC", "Bhikaji Cama Place", "Rajendra Place", "Jhandewalan", "Delhi Aerocity",
        "Supreme Court", "Lok Kalyan Marg", "Indraprastha",
    ],
    "MARKET": [
        "Chandni Chowk", "Chawri Bazar", "Karol Bagh", "Lajpat Nagar", "Sarojini Nagar",
        "Khan Market", "Saket", "Noida Sector 18", "Dilli Haat INA", "South Extension",
        "Rajouri Garden", "Lal Qila", "Jama Masjid", "Greater Kailash", "Kirti Nagar",
    ],
    "TRANSPORT_HUB": ["New Delhi", "Kashmere Gate", "Sarai Kale Khan Nizamuddin", "Dhaula Kuan"],
    "AIRPORT": ["IGI Airport", "Terminal 1 IGI Airport"],
    "EDUCATION": [
        "Vishwavidyalaya", "IIT Delhi", "Jamia Millia Islamia",
        "Durgabai Deshmukh South Campus", "AIIMS",
    ],
}


def slug(name: str) -> str:
    return (
        name.upper()
        .replace(".", "")
        .replace("-", " ")
        .replace("  ", " ")
        .strip()
        .replace(" ", "_")
    )


def main() -> None:
    category_of = {s: cat for cat, names in CATEGORIES.items() for s in names}

    station_lines: dict[str, list[str]] = {}
    connections = []
    for line, seq in LINES.items():
        for i, (name, dist) in enumerate(seq):
            station_lines.setdefault(name, [])
            if line not in station_lines[name]:
                station_lines[name].append(line)
            if i > 0:
                prev = seq[i - 1][0]
                connections.append((slug(prev), slug(name), line, dist))

    unknown = set(category_of) - set(station_lines)
    if unknown:
        raise SystemExit(f"Categorised stations missing from network: {sorted(unknown)}")

    for out in OUTPUTS:
        out.mkdir(parents=True, exist_ok=True)
        with open(out / "stations.csv", "w", newline="") as f:
            w = csv.writer(f)
            w.writerow(["id", "name", "category", "lines"])
            for name in sorted(station_lines):
                w.writerow([slug(name), name, category_of.get(name, "RESIDENTIAL"),
                            "|".join(station_lines[name])])
        with open(out / "connections.csv", "w", newline="") as f:
            w = csv.writer(f)
            w.writerow(["from_id", "to_id", "line", "distance_km"])
            w.writerows(connections)

    interchanges = [s for s, ls in station_lines.items() if len(ls) > 1]
    print(f"{len(station_lines)} stations, {len(connections)} connections, "
          f"{len(interchanges)} interchanges -> written to {len(OUTPUTS)} locations")


if __name__ == "__main__":
    main()
