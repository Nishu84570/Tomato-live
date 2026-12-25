import {
    useEffect,
    useState,
} from "react";

import "../styles/components/ResetCountdown.css";


const DAY_MS = 24 * 60 * 60 * 1000;

const IST_OFFSET_MS =
    (5 * 60 + 30) * 60 * 1000;


// =====================================================
// CALCULATE NEXT RESET IN IST
// =====================================================

function getNextResetTime(now, period) {

    const indianDay = Math.floor(

        (now + IST_OFFSET_MS) / DAY_MS

    );

    let remainingDays = 1;


    // Weekly reset: Monday, 12:00 AM IST.

    if (period === "weekly") {

        const dayOfWeek = new Date(

            indianDay * DAY_MS

        ).getUTCDay();


        remainingDays =

            (8 - dayOfWeek) % 7 || 7;
    }


    return (

        (indianDay + remainingDays) * DAY_MS

        - IST_OFFSET_MS

    );
}


// =====================================================
// FORMAT COUNTDOWN
// =====================================================

function formatCountdown(seconds, period) {

    const safeSeconds =
        Math.max(0, seconds);

    const days =
        Math.floor(safeSeconds / 86400);

    const hours =
        Math.floor(
            (safeSeconds % 86400) / 3600
        );

    const minutes =
        Math.floor(
            (safeSeconds % 3600) / 60
        );

    const remainingSeconds =
        safeSeconds % 60;


    const time = [

        hours,

        minutes,

        remainingSeconds,

    ].map(value =>

        String(value).padStart(2, "0")

    ).join(":");


    if (
        period === "weekly" &&
        days > 0
    ) {

        return `${days}d ${time}`;
    }

    return time;
}


// =====================================================
// REUSABLE RESET COUNTDOWN
// =====================================================

export default function ResetCountdown({

    period = "daily",

    label = "",

}) {

    const [now, setNow] =
        useState(() => Date.now());


    useEffect(() => {

        function updateTime() {

            setNow(Date.now());
        }


        const timer = window.setInterval(

            updateTime,

            1000

        );


        window.addEventListener(

            "focus",

            updateTime

        );


        document.addEventListener(

            "visibilitychange",

            updateTime

        );


        return () => {

            window.clearInterval(timer);

            window.removeEventListener(

                "focus",

                updateTime

            );

            document.removeEventListener(

                "visibilitychange",

                updateTime

            );
        };

    }, []);


    const resetTime = getNextResetTime(

        now,

        period

    );


    const remainingSeconds = Math.max(

        0,

        Math.ceil(
            (resetTime - now) / 1000
        )

    );


    const urgent =
        remainingSeconds <= 300;


    return (

        <span

            className={[

                "reward-reset-countdown",

                `reset-${period}`,

                urgent
                    ? "reset-urgent"
                    : "",

            ].join(" ")}

            role="timer"

            aria-live="off"

        >

            {label && (

                <span className="reset-countdown-label">

                    {label}

                </span>

            )}


            <span className="reset-countdown-value">

                {formatCountdown(

                    remainingSeconds,

                    period

                )}

            </span>

        </span>

    );
}