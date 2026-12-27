/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.extractor.innertube

import com.grack.nanojson.JsonParser
import dev.crazo7924.onlymusic.core.ArtistRef
import dev.crazo7924.onlymusic.core.MediaInfoType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InnertubeParsersTest {

    @Test
    fun parseSearchSongs_singleArtistWithBrowseId() {
        val json = JsonParser.`object`().from(SEARCH_SINGLE_ARTIST_JSON)

        val items = InnertubeParsers.parseSearchSongs(json)

        assertEquals(1, items.size)
        val item = items.first()
        assertEquals("jnXLjwBduvg", item.id)
        assertEquals("FEEL NOTHING", item.title)
        assertEquals("The Plot In You", item.artist)
        assertEquals(MediaInfoType.STREAM, item.infoType)
        assertEquals("https://music.youtube.com/watch?v=jnXLjwBduvg", item.mediaUri)
        assertEquals("https://lh3.googleusercontent.com/large=w544-h544", item.thumbnailUri)
        assertEquals(217_000L, item.duration)
        assertEquals(
            listOf(ArtistRef(id = "UC3rg3I7OgjcT8lqydbj4Geg", name = "The Plot In You")),
            item.artists,
        )
    }

    @Test
    fun parseSearchSongs_multiArtistFiltersOutAlbum() {
        val json = JsonParser.`object`().from(SEARCH_MULTI_ARTIST_JSON)

        val items = InnertubeParsers.parseSearchSongs(json)

        assertEquals(1, items.size)
        val item = items.first()
        assertEquals("collab123", item.id)
        assertEquals("Artist One, Artist Two", item.artist)
        assertEquals(
            listOf(
                ArtistRef(id = "UC_ARTIST_1", name = "Artist One"),
                ArtistRef(id = "UC_ARTIST_2", name = "Artist Two"),
            ),
            item.artists,
        )
        assertEquals(245_000L, item.duration)
    }

    @Test
    fun parseRadioPage_extractsTypedArtistsAndContinuation() {
        val json = JsonParser.`object`().from(RADIO_PAGE_JSON)

        val page = InnertubeParsers.parseRadioPage(
            response = json,
            videoId = "jnXLjwBduvg",
            playlistId = "RDAMVMjnXLjwBduvg",
        )

        assertEquals(1, page.items.size)
        val item = page.items.first()
        assertEquals("jnXLjwBduvg", item.id)
        assertEquals("FEEL NOTHING", item.title)
        assertEquals("The Plot In You, Bad Omens", item.artist)
        assertEquals(
            listOf(
                ArtistRef(id = "UC3rg3I7OgjcT8lqydbj4Geg", name = "The Plot In You"),
                ArtistRef(id = "UCSvdCVniqK4gto1-Kg04Dmg", name = "Bad Omens"),
            ),
            item.artists,
        )
        assertEquals(217_000L, item.duration)
        val state = page.nextPageState as InnertubePageState
        assertEquals(ContinuationEndpoint.NEXT, state.endpoint)
        assertEquals("RADIO_CONT_TOKEN_1", state.continuation)
        assertEquals("jnXLjwBduvg", state.videoId)
        assertEquals("RDAMVMjnXLjwBduvg", state.playlistId)
    }

    @Test
    fun parsePlaylistPage_handlesFixedDurationAndContinuationItem() {
        val json = JsonParser.`object`().from(PLAYLIST_PAGE_JSON)

        val page = InnertubeParsers.parsePlaylistPage(json, playlistId = "PL12345")

        assertEquals(1, page.items.size)
        val item = page.items.first()
        assertEquals("plItem01", item.id)
        assertEquals("Playlist Track", item.title)
        assertEquals(listOf(ArtistRef(id = null, name = "Unlinked Band")), item.artists)
        assertEquals(192_000L, item.duration)
        val state = page.nextPageState as InnertubePageState
        assertEquals(ContinuationEndpoint.BROWSE, state.endpoint)
        assertEquals("BROWSE_CONT_TOKEN_1", state.continuation)
        assertEquals("PL12345", state.playlistId)
    }

    @Test
    fun parseArtistsFromRuns_unlinkedFallbackStopsAtBulletAndSkipsTokens() {
        val runs = JsonParser.array().from(
            """
            [
              {"text": "Alpha"},
              {"text": " & "},
              {"text": "Beta"},
              {"text": " feat. "},
              {"text": "Gamma"},
              {"text": " • "},
              {"text": "Some Album"},
              {"text": " • "},
              {"text": "2024"}
            ]
            """.trimIndent(),
        )

        val artists = InnertubeParsers.parseArtistsFromRuns(runs)

        assertEquals(
            listOf(
                ArtistRef(id = null, name = "Alpha"),
                ArtistRef(id = null, name = "Beta"),
                ArtistRef(id = null, name = "Gamma"),
            ),
            artists,
        )
    }

    @Test
    fun parseDurationMs_handlesValidAndInvalidInputs() {
        assertEquals(217_000L, InnertubeParsers.parseDurationMs("3:37"))
        assertEquals(3_723_000L, InnertubeParsers.parseDurationMs("1:02:03"))
        assertEquals(0L, InnertubeParsers.parseDurationMs(""))
        assertEquals(0L, InnertubeParsers.parseDurationMs(null))
        assertEquals(0L, InnertubeParsers.parseDurationMs("invalid"))
        assertEquals(0L, InnertubeParsers.parseDurationMs("1:2:3:4"))
    }

    @Test
    fun selectBestThumbnail_picksLargestDimension() {
        val thumbnails = JsonParser.array().from(
            """
            [
              {"url": "https://img/small", "width": 60, "height": 60},
              {"url": "https://img/wide", "width": 544, "height": 306},
              {"url": "https://img/med", "width": 226, "height": 226}
            ]
            """.trimIndent(),
        )

        assertEquals("https://img/wide", InnertubeParsers.selectBestThumbnail(thumbnails))
        assertNull(InnertubeParsers.selectBestThumbnail(null))
    }

    @Test
    fun extractVideoId_handlesCommonForms() {
        assertEquals(
            "jnXLjwBduvg",
            InnertubeParsers.extractVideoId("https://music.youtube.com/watch?v=jnXLjwBduvg&list=RD"),
        )
        assertEquals(
            "jnXLjwBduvg",
            InnertubeParsers.extractVideoId("https://www.youtube.com/watch?feature=share&v=jnXLjwBduvg"),
        )
        assertEquals(
            "jnXLjwBduvg",
            InnertubeParsers.extractVideoId("https://youtu.be/jnXLjwBduvg?t=12"),
        )
        assertEquals("jnXLjwBduvg", InnertubeParsers.extractVideoId("jnXLjwBduvg"))
        assertTrue(InnertubeParsers.extractVideoId("https://music.youtube.com/watch?list=PL123").isEmpty())
    }

    @Test
    fun extractPlaylistId_handlesCommonForms() {
        assertEquals(
            "PL123abc",
            InnertubeParsers.extractPlaylistId("https://music.youtube.com/playlist?list=PL123abc&si=xyz"),
        )
        assertEquals(
            "RDAMVMjnXLjwBduvg",
            InnertubeParsers.extractPlaylistId("https://music.youtube.com/watch?v=jnXLjwBduvg&list=RDAMVMjnXLjwBduvg"),
        )
        assertEquals("PL123abc", InnertubeParsers.extractPlaylistId("PL123abc"))
        assertNull(InnertubeParsers.extractPlaylistId("https://music.youtube.com/watch?v=jnXLjwBduvg"))
        assertNull(InnertubeParsers.extractPlaylistId("   "))
    }

    companion object {
        private val SEARCH_SINGLE_ARTIST_JSON = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "musicShelfRenderer": {
                                  "contents": [
                                    {
                                      "musicResponsiveListItemRenderer": {
                                        "playlistItemData": {"videoId": "jnXLjwBduvg"},
                                        "thumbnail": {
                                          "musicThumbnailRenderer": {
                                            "thumbnail": {
                                              "thumbnails": [
                                                {"url": "https://lh3.googleusercontent.com/small=w60-h60", "width": 60, "height": 60},
                                                {"url": "https://lh3.googleusercontent.com/large=w544-h544", "width": 544, "height": 544}
                                              ]
                                            }
                                          }
                                        },
                                        "flexColumns": [
                                          {
                                            "musicResponsiveListItemFlexColumnRenderer": {
                                              "text": {"runs": [{"text": "FEEL NOTHING"}]}
                                            }
                                          },
                                          {
                                            "musicResponsiveListItemFlexColumnRenderer": {
                                              "text": {
                                                "runs": [
                                                  {
                                                    "text": "The Plot In You",
                                                    "navigationEndpoint": {
                                                      "browseEndpoint": {
                                                        "browseId": "UC3rg3I7OgjcT8lqydbj4Geg",
                                                        "browseEndpointContextSupportedConfigs": {
                                                          "browseEndpointContextMusicConfig": {
                                                            "pageType": "MUSIC_PAGE_TYPE_ARTIST"
                                                          }
                                                        }
                                                      }
                                                    }
                                                  },
                                                  {"text": " • "},
                                                  {"text": "3:37"}
                                                ]
                                              }
                                            }
                                          }
                                        ]
                                      }
                                    }
                                  ]
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        private val SEARCH_MULTI_ARTIST_JSON = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "musicShelfRenderer": {
                                  "contents": [
                                    {
                                      "musicResponsiveListItemRenderer": {
                                        "overlay": {
                                          "musicItemThumbnailOverlayRenderer": {
                                            "content": {
                                              "musicPlayButtonRenderer": {
                                                "playNavigationEndpoint": {
                                                  "watchEndpoint": {"videoId": "collab123"}
                                                }
                                              }
                                            }
                                          }
                                        },
                                        "flexColumns": [
                                          {
                                            "musicResponsiveListItemFlexColumnRenderer": {
                                              "text": {"runs": [{"text": "Collab Song"}]}
                                            }
                                          },
                                          {
                                            "musicResponsiveListItemFlexColumnRenderer": {
                                              "text": {
                                                "runs": [
                                                  {
                                                    "text": "Artist One",
                                                    "navigationEndpoint": {
                                                      "browseEndpoint": {
                                                        "browseId": "UC_ARTIST_1",
                                                        "browseEndpointContextSupportedConfigs": {
                                                          "browseEndpointContextMusicConfig": {
                                                            "pageType": "MUSIC_PAGE_TYPE_ARTIST"
                                                          }
                                                        }
                                                      }
                                                    }
                                                  },
                                                  {"text": " & "},
                                                  {
                                                    "text": "Artist Two",
                                                    "navigationEndpoint": {
                                                      "browseEndpoint": {
                                                        "browseId": "UC_ARTIST_2",
                                                        "browseEndpointContextSupportedConfigs": {
                                                          "browseEndpointContextMusicConfig": {
                                                            "pageType": "MUSIC_PAGE_TYPE_ARTIST"
                                                          }
                                                        }
                                                      }
                                                    }
                                                  },
                                                  {"text": " • "},
                                                  {
                                                    "text": "Not An Artist Album",
                                                    "navigationEndpoint": {
                                                      "browseEndpoint": {
                                                        "browseId": "MPREb_ALBUM_1",
                                                        "browseEndpointContextSupportedConfigs": {
                                                          "browseEndpointContextMusicConfig": {
                                                            "pageType": "MUSIC_PAGE_TYPE_ALBUM"
                                                          }
                                                        }
                                                      }
                                                    }
                                                  },
                                                  {"text": " • "},
                                                  {"text": "4:05"}
                                                ]
                                              }
                                            }
                                          }
                                        ]
                                      }
                                    }
                                  ]
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        private val RADIO_PAGE_JSON = """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                  "tabbedRenderer": {
                    "watchNextTabbedResultsRenderer": {
                      "tabs": [
                        {
                          "tabRenderer": {
                            "content": {
                              "musicQueueRenderer": {
                                "content": {
                                  "playlistPanelRenderer": {
                                    "contents": [
                                      {
                                        "playlistPanelVideoRenderer": {
                                          "videoId": "jnXLjwBduvg",
                                          "title": {"runs": [{"text": "FEEL NOTHING"}]},
                                          "longBylineText": {
                                            "runs": [
                                              {
                                                "text": "The Plot In You",
                                                "navigationEndpoint": {
                                                  "browseEndpoint": {
                                                    "browseId": "UC3rg3I7OgjcT8lqydbj4Geg",
                                                    "browseEndpointContextSupportedConfigs": {
                                                      "browseEndpointContextMusicConfig": {
                                                        "pageType": "MUSIC_PAGE_TYPE_ARTIST"
                                                      }
                                                    }
                                                  }
                                                }
                                              },
                                              {"text": " & "},
                                              {
                                                "text": "Bad Omens",
                                                "navigationEndpoint": {
                                                  "browseEndpoint": {
                                                    "browseId": "UCSvdCVniqK4gto1-Kg04Dmg",
                                                    "browseEndpointContextSupportedConfigs": {
                                                      "browseEndpointContextMusicConfig": {
                                                        "pageType": "MUSIC_PAGE_TYPE_ARTIST"
                                                      }
                                                    }
                                                  }
                                                }
                                              },
                                              {"text": " • "},
                                              {
                                                "text": "DISPOSE",
                                                "navigationEndpoint": {
                                                  "browseEndpoint": {
                                                    "browseId": "MPREb_DISPOSE",
                                                    "browseEndpointContextSupportedConfigs": {
                                                      "browseEndpointContextMusicConfig": {
                                                        "pageType": "MUSIC_PAGE_TYPE_ALBUM"
                                                      }
                                                    }
                                                  }
                                                }
                                              }
                                            ]
                                          },
                                          "lengthText": {"runs": [{"text": "3:37"}]},
                                          "thumbnail": {
                                            "thumbnails": [
                                              {"url": "https://img/radio", "width": 120, "height": 120}
                                            ]
                                          }
                                        }
                                      }
                                    ],
                                    "continuations": [
                                      {
                                        "nextRadioContinuationData": {
                                          "continuation": "RADIO_CONT_TOKEN_1"
                                        }
                                      }
                                    ]
                                  }
                                }
                              }
                            }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        private val PLAYLIST_PAGE_JSON = """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "secondaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "musicPlaylistShelfRenderer": {
                            "contents": [
                              {
                                "musicResponsiveListItemRenderer": {
                                  "playlistItemData": {"videoId": "plItem01"},
                                  "flexColumns": [
                                    {
                                      "musicResponsiveListItemFlexColumnRenderer": {
                                        "text": {"runs": [{"text": "Playlist Track"}]}
                                      }
                                    },
                                    {
                                      "musicResponsiveListItemFlexColumnRenderer": {
                                        "text": {"runs": [{"text": "Unlinked Band"}, {"text": " • "}, {"text": "Album"}]}
                                      }
                                    }
                                  ],
                                  "fixedColumns": [
                                    {
                                      "musicResponsiveListItemFixedColumnRenderer": {
                                        "text": {"runs": [{"text": "3:12"}]}
                                      }
                                    }
                                  ]
                                }
                              },
                              {
                                "continuationItemRenderer": {
                                  "continuationEndpoint": {
                                    "continuationCommand": {
                                      "token": "BROWSE_CONT_TOKEN_1"
                                    }
                                  }
                                }
                              }
                            ]
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()
    }
}
