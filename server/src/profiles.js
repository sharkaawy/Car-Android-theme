// Car profiles: how to read the readings a maker keeps to itself (engine oil, gearbox fluid, the gear …) on the screen.
// Sent inside the signed /api/check reply to a screen whose copy is older (it says its version as "pv"), so a new car is added
// by raising "v" and deploying, without a new app. The app has the same set built in (shared/.../CarProfiles.kt BUILTIN_JSON);
// raise "v" here whenever this changes. Only read requests (21xx, 22xxxx) and the normal or extended sessions are accepted by the app.
export const PROFILES = {
 "v": 2,
 "profiles": [
  {
   "id": "hkmc-6at",
   "name": "Hyundai / Kia",
   "makes": [
    "hyundai",
    "kia"
   ],
   "from": 2008,
   "to": 2021,
   "fallback": true,
   "blocks": [
    {
     "header": "7E0",
     "request": "2101",
     "every": 10,
     "fields": [
      {
       "id": "oil",
       "byte": 34,
       "scale": 0.75,
       "offset": -48,
       "min": -30,
       "max": 170
      },
      {
       "id": "_coolant",
       "byte": 25,
       "scale": 0.75,
       "offset": -48,
       "near": 5,
       "tol": 4
      }
     ]
    },
    {
     "header": "7E1",
     "session": "1081",
     "request": "21A0",
     "lead": [
      255
     ],
     "every": 1,
     "fields": [
      {
       "id": "atf",
       "byte": 13,
       "offset": -40,
       "min": -40,
       "max": 160
      },
      {
       "id": "gear",
       "byte": 21,
       "min": 1,
       "max": 8,
       "optional": true
      },
      {
       "id": "lock",
       "byte": 22,
       "mask": 16
      },
      {
       "id": "eng_rpm",
       "byte": 4,
       "len": 2,
       "scale": 0.25,
       "min": 0,
       "max": 8000,
       "near": 12,
       "tol": 300,
       "pct": 0.25
      },
      {
       "id": "turb_rpm",
       "byte": 9,
       "len": 2,
       "scale": 0.25,
       "min": 0,
       "max": 8000
      },
      {
       "id": "out_rpm",
       "byte": 11,
       "len": 2,
       "scale": 0.25,
       "min": 0,
       "max": 8000
      }
     ]
    }
   ],
   "record": [
    {
     "header": "7E0",
     "requests": [
      "2101",
      "2102",
      "2106",
      "2107",
      "2127",
      "21F1",
      "21F2"
     ]
    },
    {
     "header": "7E1",
     "session": "1081",
     "requests": [
      "21A0",
      "21A1"
     ]
    }
   ]
  },
  {
   "id": "toyota",
   "name": "Toyota",
   "makes": [
    "toyota"
   ],
   "from": 2005,
   "to": 2030,
   "blocks": [],
   "record": [
    {
     "header": "7E0",
     "requests": [
      "2101",
      "2103",
      "2104",
      "2106",
      "2107",
      "2147",
      "2149"
     ]
    },
    {
     "header": "7E1",
     "requests": [
      "2101",
      "2182",
      "2183",
      "2185",
      "2187",
      "2189"
     ]
    }
   ]
  },
  {
   "id": "nissan",
   "name": "Nissan / Infiniti",
   "makes": [
    "nissan"
   ],
   "from": 2005,
   "to": 2030,
   "blocks": [],
   "record": [
    {
     "header": "7E0",
     "requests": [
      "2101",
      "2102",
      "2103",
      "221103",
      "221104",
      "221110",
      "22110E"
     ]
    },
    {
     "header": "7E1",
     "requests": [
      "2101",
      "2102",
      "2103",
      "221103",
      "221104",
      "221110",
      "22110E",
      "221201"
     ]
    }
   ]
  },
  {
   "id": "gm",
   "name": "GMC / Chevrolet",
   "makes": [
    "gm"
   ],
   "from": 2005,
   "to": 2030,
   "blocks": [],
   "record": [
    {
     "header": "7E0",
     "requests": [
      "221154",
      "22119C",
      "221131",
      "221310",
      "22132A",
      "221940"
     ]
    },
    {
     "header": "7E2",
     "requests": [
      "221940",
      "221941",
      "221942",
      "22197E",
      "221124",
      "22199A"
     ]
    }
   ]
  }
 ]
};
