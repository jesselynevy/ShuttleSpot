package com.beg.shuttlespot.data.local

// Overview: Defines outbox operation for the data local area of ShuttleSpot.

enum class OutboxOperation { SAVE_PRIMARY_SELECTION, SUBMIT_BOARDING_INTENT, CANCEL_BOARDING_INTENT, PUBLISH_VEHICLE_LOCATION }
